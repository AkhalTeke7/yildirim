package com.pricealert.dossier.ui.components

import android.content.ClipboardManager
import android.content.Context
import android.net.Uri
import java.io.File

/**
 * Reading a screenshot off the system clipboard.
 *
 * Share sheets and screenshot tools hand the clipboard a bare `content://` URI that
 * carries no persisted read grant, and the grant it does carry ends at the paste —
 * so the image is copied into our own cache the moment the user asks for it. The
 * cached file is a real file, which is what every store path in the app already
 * handles (`ContentResolver` opens `file://` URIs just fine).
 *
 * Returns null when the clipboard holds no image we can read — plain text, a URL
 * pasted as text, a bare bitmap with no URI attached. Callers say that out loud
 * instead of failing silently.
 */
fun clipboardImageUri(context: Context): Uri? {
    val clipboard = context.applicationContext
        .getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return null
    val clip = clipboard.primaryClip ?: return null
    if (clip.itemCount == 0) return null
    val uri = clip.getItemAt(0)?.uri ?: return null
    val description = clipboard.primaryClipDescription
    val claimedImage = (0 until (description?.mimeTypeCount ?: 0))
        .mapNotNull { description?.getMimeType(it) }
        .any { it.startsWith("image", ignoreCase = true) }
    val resolved = runCatching { context.contentResolver.getType(uri) }.getOrNull()
    val isImage = resolved?.startsWith("image", ignoreCase = true) == true || claimedImage
    if (!isImage) return null
    val extension = when {
        (resolved ?: "").contains("png", ignoreCase = true) ||
            (0 until (description?.mimeTypeCount ?: 0)).mapNotNull { description?.getMimeType(it) }
                .any { it.contains("png", ignoreCase = true) } -> "png"
        (resolved ?: "").contains("webp", ignoreCase = true) -> "webp"
        else -> "jpg"
    }
    val dir = File(context.cacheDir, "clipboard-paste").apply { mkdirs() }
    val out = File(dir, "paste-${System.nanoTime()}.$extension")
    return runCatching {
        context.contentResolver.openInputStream(uri)?.use { input ->
            out.outputStream().use { output -> input.copyTo(output) }
        } ?: return null
        Uri.fromFile(out)
    }.getOrNull()
}
