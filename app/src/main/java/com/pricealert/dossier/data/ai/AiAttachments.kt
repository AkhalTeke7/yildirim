package com.pricealert.dossier.data.ai

import android.content.ContentResolver
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.provider.OpenableColumns
import android.util.Base64
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * One attachment staged for an AI turn.
 *
 * Images are re-encoded to a bounded JPEG before they ever reach the runner —
 * the phone's request body is capped, and a 12 MP camera shot would not fit.
 * Text-like files are inlined into the prompt, so any model can read them;
 * [kind][AiAttachment.KIND_TEXT] payloads are plain UTF-8.
 */
data class AiAttachment(
    val name: String,
    val mime: String,
    /** [KIND_IMAGE] → vision block for the model; [KIND_TEXT] → inlined into the prompt. */
    val kind: String,
    /** Raw base64 (no data: prefix) for images; the file contents for text files. */
    val payload: String,
) {
    companion object {
        const val KIND_IMAGE = "image"
        const val KIND_TEXT = "text"
        const val KIND_PDF = "pdf"
    }
}

/** A picked file that cannot be used, with a message safe to show the user. */
class AttachmentException(message: String) : Exception(message)

/**
 * Reading picked files into [AiAttachment]s. Kept out of the ViewModel so both
 * the Bento screen and (later) a Classic composer can share it.
 */
object AiAttachments {
    const val MAX_ATTACHMENTS = 4

    private const val MAX_TEXT_BYTES = 220 * 1024
    private const val MAX_IMAGE_LONG_EDGE = 1568
    private const val TARGET_BASE64_CHARS = 3_400_000 // mirror MAX_IMAGE_CHARS in image-downscale.js

    private val TEXT_MIME_PREFIXES = listOf("text/")
    private val TEXT_MIMES = setOf(
        "application/json", "application/xml", "application/x-yaml", "application/yaml",
        "application/xhtml+xml", "application/csv", "application/x-sh",
    )
    private val TEXT_EXTENSIONS = setOf(
        "txt", "md", "markdown", "csv", "tsv", "json", "xml", "yml", "yaml", "log",
        "ini", "cfg", "conf", "kt", "kts", "java", "js", "ts", "tsx", "py", "pine",
        "gradle", "html", "htm", "css", "scss", "sh", "bat", "ps1", "sql", "toml",
    )

    fun isProbablyText(mime: String, name: String): Boolean {
        val m = mime.lowercase()
        if (TEXT_MIME_PREFIXES.any { m.startsWith(it) }) return true
        if (m in TEXT_MIMES) return true
        val ext = name.substringAfterLast('.', "").lowercase()
        return ext.isNotEmpty() && ext in TEXT_EXTENSIONS
    }

    fun isProbablyImage(mime: String, name: String): Boolean {
        if (mime.lowercase().startsWith("image/")) return true
        val ext = name.substringAfterLast('.', "").lowercase()
        return ext in setOf("png", "jpg", "jpeg", "webp", "gif", "bmp", "heic")
    }

    private const val MAX_PDF_BYTES = 3 * 1024 * 1024

    /** Read one picked Uri, or throw [AttachmentException] with a user-safe reason. */
    suspend fun read(context: Context, uri: Uri): AiAttachment = withContext(Dispatchers.IO) {
        val resolver = context.contentResolver
        val name = queryDisplayName(resolver, uri) ?: "attachment"
        val mime = resolver.getType(uri)?.lowercase().orEmpty()
        when {
            isProbablyImage(mime, name) -> readImage(resolver, uri, name)
            isProbablyPdf(mime, name) -> readPdf(resolver, uri, name)
            isProbablyText(mime, name) -> readText(resolver, mime, uri, name)
            // Anything else is welcome too: if the bytes decode as mostly-printable
            // text we inline them; true binaries get a plain message, not garbage.
            else -> readUnknown(resolver, mime, uri, name)
        }
    }

    private fun isProbablyPdf(mime: String, name: String): Boolean =
        mime == "application/pdf" || name.substringAfterLast('.', "").lowercase() == "pdf"

    private fun readPdf(resolver: ContentResolver, uri: Uri, name: String): AiAttachment {
        val bytes = resolver.openInputStream(uri)?.use { it.readBytes() }
            ?: throw AttachmentException("«$name» could not be read")
        if (bytes.size > MAX_PDF_BYTES) {
            throw AttachmentException("«$name» is too big — PDFs up to ${MAX_PDF_BYTES / (1024 * 1024)} MB can be sent")
        }
        if (bytes.isEmpty()) throw AttachmentException("«$name» is empty")
        return AiAttachment(
            name = name, mime = "application/pdf", kind = AiAttachment.KIND_PDF,
            payload = Base64.encodeToString(bytes, Base64.NO_WRAP),
        )
    }

    /** Sample the first bytes: a printable ratio over the control-character floor means text. */
    private fun decodesAsText(sample: ByteArray): Boolean {
        if (sample.isEmpty()) return false
        var control = 0
        for (b in sample) {
            val v = b.toInt() and 0xff
            val printable = v == 9 || v == 10 || v == 13 || v >= 32
            if (!printable) control++
        }
        return control.toDouble() / sample.size <= 0.15
    }

    private fun readUnknown(resolver: ContentResolver, mime: String, uri: Uri, name: String): AiAttachment {
        val bytes = resolver.openInputStream(uri)?.use { stream ->
            // Only the sniffed sample first; bail out early for obvious binaries.
            val head = ByteArray(8192)
            var offset = 0
            while (offset < head.size) {
                val read = stream.read(head, offset, head.size - offset)
                if (read < 0) break
                offset += read
            }
            head to offset
        } ?: throw AttachmentException("«$name» could not be read")
        val (head, headSize) = bytes
        if (!decodesAsText(head.copyOf(headSize))) {
            throw AttachmentException(
                "«$name» looks like a binary format the AI cannot read yet — convert it to PDF or a text-like export first.",
            )
        }
        return readText(resolver, mime, uri, name)
    }

    // ---- images ---------------------------------------------------------

    private fun readImage(resolver: ContentResolver, uri: Uri, name: String): AiAttachment {
        val bytes = resolver.openInputStream(uri)?.use { it.readBytes() }
            ?: throw AttachmentException("«$name» could not be read")
        if (bytes.size > 24 * 1024 * 1024) {
            throw AttachmentException("«$name» is too big — send a smaller picture")
        }
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        val (w, h) = bounds.outWidth to bounds.outHeight
        if (w <= 0 || h <= 0) {
            throw AttachmentException("«$name» does not look like an image the phone can decode")
        }
        var sample = 1
        while (maxOf(w, h) / sample > MAX_IMAGE_LONG_EDGE) sample *= 2
        val decoded = BitmapFactory.decodeByteArray(
            bytes, 0, bytes.size,
            BitmapFactory.Options().apply {
                inSampleSize = sample
                inPreferredConfig = Bitmap.Config.ARGB_8888
            },
        ) ?: throw AttachmentException("«$name» does not look like an image the phone can decode")

        // Step down quality until the base64 payload fits the request budget.
        var bitmap = decoded
        for ((targetEdge, quality) in listOf(
            MAX_IMAGE_LONG_EDGE to 82, MAX_IMAGE_LONG_EDGE to 68, 1200 to 72, 900 to 62, 720 to 55,
        )) {
            val scaled = scaleToLongEdge(bitmap, targetEdge)
            val out = java.io.ByteArrayOutputStream()
            scaled.compress(Bitmap.CompressFormat.JPEG, quality, out)
            if (scaled !== bitmap) scaled.recycle()
            val base64 = Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
            if (base64.length <= TARGET_BASE64_CHARS) {
                if (bitmap !== decoded) bitmap.recycle()
                decoded.recycle()
                return AiAttachment(name = name, mime = "image/jpeg", kind = AiAttachment.KIND_IMAGE, payload = base64)
            }
        }
        decoded.recycle()
        throw AttachmentException("«$name» is too detailed even after resizing — crop it and try again")
    }

    private fun scaleToLongEdge(bitmap: Bitmap, edge: Int): Bitmap {
        val largest = maxOf(bitmap.width, bitmap.height)
        if (largest <= edge) return bitmap
        val scale = edge.toFloat() / largest
        return Bitmap.createScaledBitmap(bitmap, (bitmap.width * scale).toInt().coerceAtLeast(1), (bitmap.height * scale).toInt().coerceAtLeast(1), true)
    }

    // ---- text -----------------------------------------------------------

    private fun readText(resolver: ContentResolver, mime: String, uri: Uri, name: String): AiAttachment {
        val bytes = resolver.openInputStream(uri)?.use { stream ->
            val buffer = java.io.ByteArrayOutputStream()
            val chunk = ByteArray(16 * 1024)
            while (true) {
                val read = stream.read(chunk)
                if (read < 0) break
                if (buffer.size() + read > MAX_TEXT_BYTES) {
                    throw AttachmentException("«$name» is too big for a text attachment (max ${MAX_TEXT_BYTES / 1024} KB)")
                }
                buffer.write(chunk, 0, read)
            }
            buffer.toByteArray()
        } ?: throw AttachmentException("«$name» could not be read")
        val text = bytes.toString(Charsets.UTF_8)
        return AiAttachment(name = name, mime = mime.ifBlank { "text/plain" }, kind = AiAttachment.KIND_TEXT, payload = text)
    }

    private fun queryDisplayName(resolver: ContentResolver, uri: Uri): String? =
        runCatching {
            resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) cursor.getString(0) else null
            }
        }.getOrNull()?.takeIf { it.isNotBlank() }

    // ---- wire format (POST /api/ai/chat) -------------------------------

    /** `true` when the active model appears able to read images (OpenAI/Google/Anthropic current models). */
    fun visionCapable(catalog: ProviderCatalog, model: String): Boolean = modelSupportsVision(catalog, model)

    /** Persian-friendly one-line marker stored in the user's message bubble. */
    fun historyMarker(attachments: List<AiAttachment>): String =
        attachments.joinToString("، ") { attachment ->
            when (attachment.kind) {
                AiAttachment.KIND_IMAGE -> "🖼 تصویر: ${attachment.name}"
                AiAttachment.KIND_PDF -> "📄 PDF: ${attachment.name}"
                else -> "📄 فایل: ${attachment.name}"
            }
        }
}

/** PDF attachments ride the providers with a native document block (Claude, Gemini). */
fun modelSupportsPdf(catalog: ProviderCatalog): Boolean =
    catalog.kind == "anthropic" || catalog.kind == "google"

/** Does this model appear able to read images? Unknown/custom models answer only when the name hints vision. */
fun modelSupportsVision(catalog: ProviderCatalog, model: String): Boolean {
    if (catalog.kind == "demo") return false
    val id = catalog.id.lowercase()
    val m = model.lowercase()
    val visionHint = listOf(
        "gpt-4o", "gpt-4.1", "o3", "o4-mini", "vision", "-vl", "vl-", "vl:", "pixtral", "llava",
        "claude", "gemini", "qwen2.5-vl", "qwen2-vl", "deepseek-vl", "grok-2-vision", "llama-3.2",
    )
    if (visionHint.any { m.contains(it) }) return true
    return when (id) {
        "anthropic", "google", "openai", "mistral" -> true
        "groq" -> false
        else -> false // custom endpoints: only an explicit vision-ish model name counts
    }
}
