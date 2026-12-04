package com.pricealert.dossier.ui.journal
import com.pricealert.dossier.ui.theme.corner

import com.pricealert.dossier.ui.bento.BentoCornerClose
import com.pricealert.dossier.ui.bento.BentoTone
import com.pricealert.dossier.ui.components.BentoIcon

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.text.Layout
import android.text.StaticLayout
import android.text.TextDirectionHeuristics
import android.text.TextPaint
import android.text.TextUtils
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.FileDownload
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import com.pricealert.dossier.ui.i18n.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.FileProvider
import com.pricealert.dossier.R
import com.pricealert.dossier.data.db.TradeEntity
import com.pricealert.dossier.ui.components.ButtonVariant
import com.pricealert.dossier.ui.components.DossierButton
import com.pricealert.dossier.ui.components.DossierTextField
import com.pricealert.dossier.ui.components.MonoLabel
import com.pricealert.dossier.ui.theme.Dossier
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.text.NumberFormat
import java.util.Locale
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * A paper stock: the paper, the ink and the chart panel move together, so a theme
 * can never leave dark text on a dark card.
 *
 * The ids and the hex values are the same as `CARD_THEMES` in
 * `assets/remote/js/share-card.js`, and `tools/tests/check-share-presets.py`
 * checks both the mirror and the contrast of every pair.
 */
internal data class CardTheme(
    val id: String,
    val label: String,
    val paper: Int,
    val card: Int,
    val border: Int,
    val ink: Int,
    val muted: Int,
    val body: Int,
    val win: Int,
    val winPill: Int,
    val winInk: Int,
    val loss: Int,
    val lossPill: Int,
    val even: Int,
    val evenPill: Int,
    val chart: Int,
    val chartRule: Int,
    val chartLabel: Int,
    val chartInk: Int,
    val chartEmpty: Int,
)

/**
 * The shareable trade card — 1200×934 card, serif display type, monospace labels
 * and one green accent, printed on one of the stocks above. Everything printed on
 * it comes from the trade's own journal fields; a block without data is skipped.
 *
 * It is the native twin of `assets/remote/js/share-card.js`: same tokens, same
 * geometry, same wording. Change one and change the other.
 */
internal object TradeCard {
    const val WIDTH = 1200
    const val HEIGHT = 934

    /**
     * How much of the screen the preview may take. The card is drawn at 1200×934, so
     * at full dialog width it is taller than the phone it is previewed on; the share is
     * what is left after the title, the pickers and the two buttons.
     */
    const val PREVIEW_SHARE = 0.5f

    const val CARD_X = 24f
    const val CARD_Y = 24f
    const val CARD_W = 1152f
    const val CARD_H = 886f
    const val CARD_RADIUS = 40f
    const val LEFT = 76f
    const val RIGHT = 1124f
    const val CONTENT_W = 1048f
    const val HEADER_TOP = 68f
    const val PAIR_TOP = 96f
    const val SETUP_TOP = 176f
    const val PILL_TOP = 204f
    const val PILL_HEIGHT = 34f
    const val PNL_LABEL_TOP = 252f
    const val PNL_TOP = 268f
    const val META_LABEL_TOP = 386f
    const val META_TOP = 406f
    const val META_GAP = 20f
    const val NOTES_LABEL_TOP = 448f
    const val NOTES_TOP = 462f
    const val NOTES_LINE = 20f
    const val NOTES_LINES = 2
    const val CHART_TOP = 508f
    const val CHART_HEIGHT = 340f
    const val CHART_RADIUS = 26f
    const val FOOTER_TOP = 854f
    const val ART_W = 470f
    const val ART_H = 506f
    const val ART_LEFT = CARD_X + CARD_W - ART_W

    /** Chart slot → timeframe, matching the 1m / 15m / 1h slots in the editor. */
    val chartSlots = listOf("1m", "15m", "1h")

    /** The stock a card is printed on when nothing else is chosen. */
    const val DEFAULT_THEME = "ink"

    private fun stock(
        id: String,
        label: String,
        paper: Long, card: Long, border: Long, ink: Long, muted: Long, body: Long,
        win: Long, winPill: Long, winInk: Long, loss: Long, lossPill: Long,
        even: Long, evenPill: Long, chart: Long, chartRule: Long,
        chartLabel: Long, chartInk: Long, chartEmpty: Long,
    ) = CardTheme(
        id = id, label = label, paper = paper.toInt(), card = card.toInt(), border = border.toInt(),
        ink = ink.toInt(), muted = muted.toInt(), body = body.toInt(), win = win.toInt(),
        winPill = winPill.toInt(), winInk = winInk.toInt(), loss = loss.toInt(),
        lossPill = lossPill.toInt(), even = even.toInt(), evenPill = evenPill.toInt(),
        chart = chart.toInt(), chartRule = chartRule.toInt(), chartLabel = chartLabel.toInt(),
        chartInk = chartInk.toInt(), chartEmpty = chartEmpty.toInt(),
    )

    /** Same order and wording as the web dialog's "Card stock" chips. */
    val themes: List<CardTheme> = listOf(
        stock(
            "ink", "Ink on cream",
            0xFFECE4D0, 0xFFF6F1E4, 0xFFD5CCB4, 0xFF1B1A17, 0xFF6B665A, 0xFF3C382F,
            0xFF0F7A47, 0xFFD6E7D0, 0xFF0D7142, 0xFFA6312B, 0xFFF1DAD3,
            0xFF57523F, 0xFFE7DEC8, 0xFF1B1A17, 0xFF34322C, 0xFFB9B19C, 0xFFF6F1E4, 0xFF8C8574,
        ),
        stock(
            "oxblood", "Oxblood",
            0xFFEFE3DC, 0xFFF8EFE9, 0xFFD9C3B7, 0xFF2A1414, 0xFF7A5A52, 0xFF4A2A26,
            0xFF0F6B43, 0xFFD2E4D8, 0xFF0C5C39, 0xFFA13A2E, 0xFFF0D6CE,
            0xFF6B4A42, 0xFFE9D6CC, 0xFF2A1414, 0xFF4A2A26, 0xFFCDA99E, 0xFFF8EFE9, 0xFFB08D82,
        ),
        stock(
            "forest", "Forest",
            0xFFE4E8DF, 0xFFF1F4EC, 0xFFC7D1C1, 0xFF16211A, 0xFF5A6A5F, 0xFF33413A,
            0xFF157A4B, 0xFFCFE6D6, 0xFF10603A, 0xFFA83A31, 0xFFEEDAD3,
            0xFF4E5C50, 0xFFDCE4D8, 0xFF16211A, 0xFF33413A, 0xFFA9BBAA, 0xFFF1F4EC, 0xFF8CA08F,
        ),
        stock(
            "slate", "Slate",
            0xFFE8E7E1, 0xFFF4F3EE, 0xFFCFCDC2, 0xFF1C1E20, 0xFF64665F, 0xFF3A3C39,
            0xFF0E7550, 0xFFD3E6DC, 0xFF0B5C3E, 0xFFA2362F, 0xFFEFD9D3,
            0xFF565A55, 0xFFE2E0D8, 0xFF23262A, 0xFF35393E, 0xFFB4B8BC, 0xFFF4F3EE, 0xFF93989B,
        ),
    )

    /** The stock named by [id], or the default one — never a half-painted card. */
    fun theme(id: String?): CardTheme = themes.firstOrNull { it.id == id } ?: themes.first()
}

internal data class TradeCardText(
    val date: String,
    val pair: String,
    val setup: String,
    val result: String,
    val direction: String,
    val pnlText: String,
    val hasPnl: Boolean,
    val meta: List<Pair<String, String>>,
    val notes: String,
    val chartLabel: String,
    val name: String,
)

private fun compact(value: String?): String = (value ?: "").replace(Regex("\\s+"), " ").trim()

/**
 * The journal blocks the card may print, and the switch the share sheet offers
 * for each — the native twin of `SHARE_SECTIONS` in `share-card.js`. A dossier
 * shared as a clean chart and a result does not have to carry its notes or its
 * tag list; date, pair, result and PnL are the card's reason to exist and stay.
 */
internal data class TradeCardSections(
    val strategies: Boolean = true,
    val tags: Boolean = true,
    val levels: Boolean = true,
    val notes: Boolean = true,
) {
    fun encode(): String = listOf(
        "strategies" to strategies,
        "tags" to tags,
        "levels" to levels,
        "notes" to notes,
    ).filter { it.second }.joinToString(",") { it.first }

    companion object {
        val ALL = TradeCardSections()

        /** Absent preference means every block; an empty string means none. */
        fun decode(saved: String?): TradeCardSections = when (saved) {
            null -> ALL
            else -> {
                val on = saved.split(',').map { it.trim() }.toSet()
                TradeCardSections(
                    strategies = "strategies" in on,
                    tags = "tags" in on,
                    levels = "levels" in on,
                    notes = "notes" in on,
                )
            }
        }
    }
}

/** The sheet's four switches, in the order both surfaces list them. */
internal val tradeCardSectionChoices: List<Pair<String, String>> = listOf(
    "strategies" to "Strategies",
    "tags" to "Tags",
    "levels" to "Entry · stop · exit",
    "notes" to "Notes",
)

internal fun TradeCardSections.isOn(id: String): Boolean = when (id) {
    "strategies" -> strategies
    "tags" -> tags
    "levels" -> levels
    "notes" -> notes
    else -> true
}

internal fun TradeCardSections.toggled(id: String): TradeCardSections = when (id) {
    "strategies" -> copy(strategies = !strategies)
    "tags" -> copy(tags = !tags)
    "levels" -> copy(levels = !levels)
    "notes" -> copy(notes = !notes)
    else -> this
}

/** Same derivation as `shareCardModel()` on the web: only real journal fields. */
internal fun tradeCardText(
    trade: TradeEntity,
    timeframe: String = "",
    chartLabel: String = "",
    name: String = "",
    sections: TradeCardSections = TradeCardSections.ALL,
): TradeCardText {
    val strategies = if (sections.strategies) journalStrategies(trade) else emptyList()
    val timeframeText = compact(trade.timeframe).ifBlank { compact(timeframe) }
    val result = journalOutcome(trade)
    // An open plan can contain a projected number, but that is not realised P&L.
    val pnl = journalPnl(trade.pnl).takeIf { result in DECIDED_OUTCOMES }
    val amount = when {
        pnl == null -> ""
        pnl > 0 -> "+" + formatAmount(pnl)
        else -> formatAmount(pnl)
    }
    // The journal is percentage-denominated, so the card always prints the percent sign.
    val pnlUnit = "%"
    val direction = compact(trade.direction).uppercase(Locale.ROOT)
    val meta = buildList {
        if (sections.strategies && strategies.isNotEmpty()) add("STRATEGIES" to strategies.joinToString(" · "))
        if (sections.tags) compact(trade.tags).takeIf { it.isNotEmpty() }?.let { add("TAGS" to it) }
        if (sections.levels) {
            compact(trade.entry).takeIf { it.isNotEmpty() }?.let { add("ENTRY" to it) }
            compact(trade.stop).takeIf { it.isNotEmpty() }?.let { add("STOP" to it) }
            // EXIT is a fill, TARGET is a plan. An entry still open has not filled
            // anything, so it shows the number it is aiming at under its own label
            // rather than an EXIT that never happened.
            val closed = result == "WIN" || result == "LOSS" || result == "BE"
            val fill = if (closed) compact(trade.exit) else compact(trade.target)
            fill.takeIf { it.isNotEmpty() }?.let { add((if (closed) "EXIT" else "TARGET") to it) }
        }
    }.take(3)
    return TradeCardText(
        date = compact(trade.journalDate),
        pair = compact(trade.pair).uppercase(Locale.ROOT),
        setup = listOf(strategies.joinToString(" · "), timeframeText).filter { it.isNotEmpty() }.joinToString(" · "),
        result = result,
        direction = if (direction == "LONG" || direction == "SHORT") direction else "",
        pnlText = if (amount.isEmpty()) "—" else "$amount $pnlUnit",
        hasPnl = amount.isNotEmpty(),
        meta = meta,
        notes = if (sections.notes) compact(trade.note) else "",
        chartLabel = compact(chartLabel).ifBlank { timeframeText },
        name = compact(name),
    )
}

private fun formatAmount(value: Double): String =
    NumberFormat.getNumberInstance(Locale.US).apply {
        minimumFractionDigits = 2
        maximumFractionDigits = 2
    }.format(value)

private val RTL_TEXT = Regex("[\u0590-\u08FF\uFB50-\uFDFF\uFE70-\uFEFF]")

internal fun isRtlText(value: String?): Boolean = RTL_TEXT.containsMatchIn(value ?: "")

private fun roundedRect(left: Float, top: Float, width: Float, height: Float, radius: Float): Path =
    Path().apply {
        addRoundRect(RectF(left, top, left + width, top + height), radius, radius, Path.Direction.CW)
    }

/** Draws with the card's four faces and top-anchored text, like the canvas renderer. */
private class CardPainter(context: Context, private val canvas: Canvas, private val colors: CardTheme) {
    private val resources = context.resources
    private val serif: Typeface = resources.getFont(R.font.fraunces_variable)
    private val mono: Typeface = resources.getFont(R.font.jetbrains_mono_variable)
    private val sans: Typeface = resources.getFont(R.font.inter_variable)
    private val persian: Typeface = resources.getFont(R.font.vazirmatn_regular)

    enum class Family { SERIF, MONO, SANS, PERSIAN }

    private fun face(family: Family): Typeface = when (family) {
        Family.SERIF -> serif
        Family.MONO -> mono
        Family.SANS -> sans
        Family.PERSIAN -> persian
    }

    fun paint(size: Float, family: Family, weight: Int, color: Int): TextPaint =
        TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = size
            typeface = face(family)
            this.color = color
            fontVariationSettings = "'wght' $weight"
        }

    private fun measure(text: String, paint: TextPaint, tracking: Float): Float {
        if (tracking == 0f) return paint.measureText(text)
        var width = 0f
        for (char in text) width += paint.measureText(char.toString()) + tracking
        return max(0f, width - tracking)
    }

    private fun trim(text: String, paint: TextPaint, tracking: Float, maxWidth: Float): String {
        var fitted = text
        while (fitted.length > 1 && measure("$fitted…", paint, tracking) > maxWidth) {
            fitted = fitted.dropLast(1)
        }
        return fitted.trimEnd() + "…"
    }

    /**
     * Draws [value] from its top edge. When [maxWidth] is tight the size shrinks
     * first and the text is only ellipsised when it still does not fit.
     */
    fun text(
        value: String,
        left: Float,
        top: Float,
        size: Float,
        family: Family = Family.MONO,
        weight: Int = 500,
        color: Int = colors.ink,
        tracking: Float = 0f,
        align: Paint.Align = Paint.Align.LEFT,
        maxWidth: Float = Float.MAX_VALUE,
        minSize: Float = 0f,
        rtl: Boolean = false,
        halo: Int? = null,
        haloWidth: Float = 6f,
    ) {
        val original = value
        if (original.isBlank()) return
        var px = size
        val floor = if (minSize > 0f) minSize else max(11f, size * 0.52f)
        var paint = paint(px, family, weight, color)
        while (px > floor && maxWidth != Float.MAX_VALUE && measure(original, paint, tracking) > maxWidth) {
            px -= 1f
            paint = paint(px, family, weight, color)
        }
        val fitted = if (maxWidth != Float.MAX_VALUE && measure(original, paint, tracking) > maxWidth) {
            trim(original, paint, tracking, maxWidth)
        } else original
        val baseline = top - paint.fontMetrics.ascent
        paint.textAlign = Paint.Align.LEFT
        val width = measure(fitted, paint, tracking)
        val startX = when (align) {
            Paint.Align.RIGHT -> left - width
            Paint.Align.CENTER -> left - width / 2f
            else -> left
        }
        if (tracking == 0f) {
            if (halo != null) {
                paint.style = Paint.Style.STROKE
                paint.strokeWidth = haloWidth
                paint.strokeJoin = Paint.Join.ROUND
                paint.color = halo
                canvas.drawText(fitted, startX, baseline, paint)
                paint.style = Paint.Style.FILL
                paint.color = color
            }
            canvas.drawText(fitted, startX, baseline, paint)
        } else {
            if (halo != null) {
                val haloPaint = TextPaint(paint).apply {
                    style = Paint.Style.STROKE
                    strokeWidth = haloWidth
                    strokeJoin = Paint.Join.ROUND
                    this.color = halo
                }
                var cursor = startX
                for (char in fitted) {
                    canvas.drawText(char.toString(), cursor, baseline, haloPaint)
                    cursor += paint.measureText(char.toString()) + tracking
                }
            }
            var cursor = startX
            for (char in fitted) {
                canvas.drawText(char.toString(), cursor, baseline, paint)
                cursor += paint.measureText(char.toString()) + tracking
            }
        }
    }

    /** The trade note: two lines, Persian shaping and right alignment when needed. */
    fun paragraph(value: String, top: Float) {
        if (value.isBlank()) return
        val rtl = isRtlText(value)
        val paint = paint(15f, if (rtl) Family.PERSIAN else Family.SANS, 400, colors.body)
        val layout = StaticLayout.Builder.obtain(value, 0, value.length, paint, TradeCard.CONTENT_W.toInt())
            .setMaxLines(TradeCard.NOTES_LINES)
            .setEllipsize(TextUtils.TruncateAt.END)
            .setIncludePad(false)
            .setAlignment(if (rtl) Layout.Alignment.ALIGN_OPPOSITE else Layout.Alignment.ALIGN_NORMAL)
            .setTextDirection(if (rtl) TextDirectionHeuristics.RTL else TextDirectionHeuristics.LTR)
            .setLineSpacing(TradeCard.NOTES_LINE - paint.fontMetrics.descent + paint.fontMetrics.ascent, 1f)
            .build()
        canvas.save()
        canvas.translate(TradeCard.LEFT, top)
        layout.draw(canvas)
        canvas.restore()
    }

    fun pill(
        left: Float,
        top: Float,
        label: String,
        color: Int,
        fill: Int? = null,
        outline: Int? = null,
        arrow: Boolean = false,
    ): Float {
        val size = 13f
        val tracking = 1.4f
        val padX = 17f
        val arrowWidth = if (arrow) 19f else 0f
        val paint = paint(size, Family.MONO, 500, color)
        val width = (padX * 2 + arrowWidth + measure(label, paint, tracking)).toInt().toFloat()
        val rect = RectF(left, top, left + width, top + TradeCard.PILL_HEIGHT)
        if (fill != null) {
            canvas.drawRoundRect(rect, TradeCard.PILL_HEIGHT / 2f, TradeCard.PILL_HEIGHT / 2f, Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = fill })
        }
        if (outline != null) {
            canvas.drawRoundRect(
                rect, TradeCard.PILL_HEIGHT / 2f, TradeCard.PILL_HEIGHT / 2f,
                Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    this.color = outline
                    style = Paint.Style.STROKE
                    strokeWidth = 1.5f
                },
            )
        }
        var cursor = left + padX
        if (arrow) {
            val cy = top + TradeCard.PILL_HEIGHT / 2f
            val cx = cursor + 5f
            val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                this.color = color
                style = Paint.Style.STROKE
                strokeWidth = 1.7f
                strokeCap = Paint.Cap.ROUND
            }
            val path = Path().apply {
                moveTo(cx - 4f, cy + 4f)
                lineTo(cx + 4f, cy - 4f)
                moveTo(cx - 1f, cy - 4f)
                lineTo(cx + 4f, cy - 4f)
                lineTo(cx + 4f, cy + 1f)
            }
            canvas.drawPath(path, stroke)
            cursor += arrowWidth
        }
        text(label, cursor, top + (TradeCard.PILL_HEIGHT - size) / 2f - 1f, size, Family.MONO, 500, color, tracking)
        return width
    }
}

/**
 * Ink artwork: grayscale, paper lifted to white, multiplied into the card's own colour,
 * left/bottom edges faded.
 *
 * The multiply happens here, on the pixels, rather than with a `PorterDuff.Mode.MULTIPLY`
 * xfermode on the canvas. PorterDuff's multiply is `[Sa * Da, Sc * Dc]`: where the layer is
 * transparent — which is the whole of the faded left and bottom edge — it *erases* the
 * card instead of leaving it alone, so the app printed a dark rectangle with a hard edge
 * where the browser printed a drawing melting into the paper. Multiplying against [paper]
 * (the card's own fill, which is what is under the artwork) and then drawing with the
 * default src-over is the same arithmetic the browser's `multiply` blend does, alpha and
 * all.
 */
private fun inkArtwork(source: Bitmap, width: Int, height: Int, paper: Int): Bitmap {
    val layer = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(layer)
    val iw = source.width
    val ih = source.height
    val scale = max(width / iw.toFloat(), height / ih.toFloat())
    val sw = width / scale
    val sh = height / scale
    val from = Rect(
        ((iw - sw) / 2f).toInt().coerceIn(0, max(0, iw - 1)),
        ((ih - sh) / 2f).toInt().coerceIn(0, max(0, ih - 1)),
        0, 0,
    )
    from.right = (from.left + sw.toInt()).coerceIn(from.left + 1, iw)
    from.bottom = (from.top + sh.toInt()).coerceIn(from.top + 1, ih)
    canvas.drawBitmap(source, from, Rect(0, 0, width, height), Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG))

    val pixels = IntArray(width * height)
    layer.getPixels(pixels, 0, width, 0, 0, width, height)
    val histogram = IntArray(256)
    val luma = IntArray(pixels.size)
    var visible = 0
    pixels.forEachIndexed { index, pixel ->
        if (android.graphics.Color.alpha(pixel) < 24) {
            luma[index] = 255
            return@forEachIndexed
        }
        val value = (0.299 * android.graphics.Color.red(pixel) +
            0.587 * android.graphics.Color.green(pixel) +
            0.114 * android.graphics.Color.blue(pixel)).toInt().coerceIn(0, 255)
        luma[index] = value
        histogram[value]++
        visible++
    }
    // White point = 95th percentile of the ink: black art on paper, so the paper is the top.
    var seen = 0
    var white = 236
    for (level in 255 downTo 0) {
        seen += histogram[level]
        if (seen >= visible * 0.95) {
            white = level.coerceIn(176, 252)
            break
        }
    }
    val black = 10
    val cardRed = android.graphics.Color.red(paper)
    val cardGreen = android.graphics.Color.green(paper)
    val cardBlue = android.graphics.Color.blue(paper)
    pixels.indices.forEach { index ->
        val ratio = ((luma[index] - black).toFloat() / (white - black)).coerceIn(0f, 1f)
        val lifted = (ratio * 255f).toInt()
        pixels[index] = android.graphics.Color.argb(
            android.graphics.Color.alpha(pixels[index]),
            lifted * cardRed / 255,
            lifted * cardGreen / 255,
            lifted * cardBlue / 255,
        )
    }
    layer.setPixels(pixels, 0, width, 0, 0, width, height)

    fun fade(shader: Shader) {
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.shader = shader
            xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN)
        }
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), paint)
    }
    fade(
        LinearGradient(
            0f, 0f, width.toFloat(), 0f,
            intArrayOf(0x00000000, 0xFF000000.toInt(), 0xFF000000.toInt()),
            floatArrayOf(0f, 0.4f, 1f), Shader.TileMode.CLAMP,
        ),
    )
    fade(
        LinearGradient(
            0f, 0f, 0f, height.toFloat(),
            intArrayOf(0xFF000000.toInt(), 0xFF000000.toInt(), 0x00000000),
            floatArrayOf(0f, 0.32f, 0.88f), Shader.TileMode.CLAMP,
        ),
    )
    return layer
}

/** Renders the shareable card. Chart and artwork are optional; trade data is required. */
internal fun renderTradeCard(
    context: Context,
    trade: TradeEntity,
    name: String = "",
    artworkSrc: String = "",
    chartSrc: String = "",
    timeframe: String = "",
    chartLabel: String = "",
    theme: String = TradeCard.DEFAULT_THEME,
    sections: TradeCardSections = TradeCardSections.ALL,
): Bitmap {
    val bitmap = Bitmap.createBitmap(TradeCard.WIDTH, TradeCard.HEIGHT, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap)
    val colors = TradeCard.theme(theme)
    val painter = CardPainter(context, canvas, colors)
    val model = tradeCardText(trade, timeframe, chartLabel, name, sections)
    // `first` paints the PnL on cream, `second`/`third` the smaller badge on its tint.
    val tone = when (model.result) {
        "WIN" -> Triple(colors.win, colors.winInk, colors.winPill)
        "LOSS" -> Triple(colors.loss, colors.loss, colors.lossPill)
        else -> Triple(colors.even, colors.even, colors.evenPill)
    }

    canvas.drawColor(colors.paper)
    val cardRect = RectF(TradeCard.CARD_X, TradeCard.CARD_Y, TradeCard.CARD_X + TradeCard.CARD_W, TradeCard.CARD_Y + TradeCard.CARD_H)
    canvas.drawRoundRect(cardRect, TradeCard.CARD_RADIUS, TradeCard.CARD_RADIUS, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = colors.card })

    // Artwork: inside the card edge, behind the text column, faded before the chart.
    if (artworkSrc.isNotBlank()) {
        val source = loadTradeImage(context, artworkSrc)
        requireNotNull(source) { "Could not load the selected artwork." }
        val layer = inkArtwork(source, TradeCard.ART_W.toInt(), TradeCard.ART_H.toInt(), colors.card)
        source.takeIf { it !== layer }?.recycle()
        canvas.save()
        canvas.clipPath(roundedRect(TradeCard.CARD_X, TradeCard.CARD_Y, TradeCard.CARD_W, TradeCard.CARD_H, TradeCard.CARD_RADIUS))
        // No xfermode: the layer already carries the multiplied colour, and src-over keeps
        // the card visible through its faded edges.
        canvas.drawBitmap(
            layer, TradeCard.ART_LEFT, TradeCard.CARD_Y,
            Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG),
        )
        canvas.restore()
        layer.recycle()
    }
    canvas.drawRoundRect(
        cardRect, TradeCard.CARD_RADIUS, TradeCard.CARD_RADIUS,
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = colors.border
            style = Paint.Style.STROKE
            strokeWidth = 2f
        },
    )

    // 1 — header
    painter.text("YILDIRIM / JOURNAL", TradeCard.LEFT, TradeCard.HEADER_TOP, 14f, tracking = 1.5f, color = colors.muted)
    if (model.date.isNotEmpty()) {
        // The date sits on the artwork's corner: a paper halo keeps it readable on ink.
        painter.text(
            model.date, TradeCard.RIGHT, TradeCard.HEADER_TOP, 14f, tracking = 1.5f,
            align = Paint.Align.RIGHT, color = colors.muted,
            halo = if (artworkSrc.isNotBlank()) colors.card else null,
        )
    }

    // 2 — left column: pair, setup, pills, realized PnL
    if (model.pair.isNotEmpty()) {
        painter.text(model.pair, TradeCard.LEFT, TradeCard.PAIR_TOP, 64f, CardPainter.Family.SERIF, 700, colors.ink, maxWidth = 640f)
    }
    if (model.setup.isNotEmpty()) {
        painter.text(model.setup, TradeCard.LEFT, TradeCard.SETUP_TOP, 17f, weight = 400, tracking = 0.6f, color = colors.muted, maxWidth = 640f)
    }
    var pillCursor = TradeCard.LEFT
    if (model.result.isNotEmpty()) {
        pillCursor += painter.pill(pillCursor, TradeCard.PILL_TOP, model.result, tone.second, fill = tone.third) + 12f
    }
    if (model.direction.isNotEmpty()) {
        painter.pill(pillCursor, TradeCard.PILL_TOP, model.direction, colors.ink, outline = colors.ink, arrow = true)
    }
    painter.text("REALIZED PNL", TradeCard.LEFT, TradeCard.PNL_LABEL_TOP, 13f, tracking = 1.6f, color = colors.muted)
    painter.text(
        model.pnlText, TradeCard.LEFT, TradeCard.PNL_TOP, 100f, CardPainter.Family.SERIF, 700,
        if (model.hasPnl) tone.first else colors.muted, maxWidth = 640f, minSize = 46f,
    )

    // 3 — journal fields row (strategies, tags, entry, exit): only the ones this trade has
    if (model.meta.isNotEmpty()) {
        val width = (TradeCard.CONTENT_W - TradeCard.META_GAP * (model.meta.size - 1)) / model.meta.size
        model.meta.forEachIndexed { index, cell ->
            val left = TradeCard.LEFT + (width + TradeCard.META_GAP) * index
            painter.text(cell.first, left, TradeCard.META_LABEL_TOP, 13f, tracking = 1.6f, color = colors.muted)
            val rtl = isRtlText(cell.second)
            painter.text(
                cell.second, left, TradeCard.META_TOP, 28f,
                if (rtl) CardPainter.Family.PERSIAN else CardPainter.Family.SERIF, 700, colors.ink,
                maxWidth = width, minSize = 14f, rtl = rtl,
            )
        }
    }

    // 4 — notes: the trade's own journal note, two lines, Persian aware
    if (model.notes.isNotEmpty()) {
        val rtl = isRtlText(model.notes)
        painter.text("NOTES", if (rtl) TradeCard.RIGHT else TradeCard.LEFT, TradeCard.NOTES_LABEL_TOP, 12f, tracking = 1.6f, color = colors.muted, align = if (rtl) Paint.Align.RIGHT else Paint.Align.LEFT)
        painter.paragraph(model.notes, TradeCard.NOTES_TOP)
    }

    // 5 — journal chart plate (the largest element on the card)
    //
    // The plate carries the chart alone: a caption strip above it ("JOURNAL CHART ·
    // 1M") ate 46px of the tallest block on the card for a label the setup line
    // already prints, so the screenshot now covers the plate from edge to edge.
    val imageTop = TradeCard.CHART_TOP
    val slotHeight = TradeCard.CHART_HEIGHT
    val chart = if (chartSrc.isNotBlank()) {
        requireNotNull(loadTradeImage(context, chartSrc)) { "Could not load the selected chart." }
    } else {
        null
    }
    // The plate is always the card's full width, and the screenshot fills that width. Hugging
    // the image left a small chart floating in the middle of the paper, and letterboxing it
    // left the two shoulders that were crossed out. Filling the width keeps the chart's own
    // proportions — the candles are never squashed and the price axis on the right edge is
    // never cropped — and a screenshot taller than the band is cropped from the middle.
    val plateLeft = TradeCard.LEFT
    val plateWidth = TradeCard.CONTENT_W
    val plateHeight = TradeCard.CHART_HEIGHT
    canvas.drawRoundRect(
        RectF(plateLeft, TradeCard.CHART_TOP, plateLeft + plateWidth, TradeCard.CHART_TOP + plateHeight),
        TradeCard.CHART_RADIUS, TradeCard.CHART_RADIUS,
        Paint(Paint.ANTI_ALIAS_FLAG).apply { color = colors.chart },
    )
    canvas.save()
    canvas.clipPath(
        roundedRect(plateLeft, TradeCard.CHART_TOP, plateWidth, plateHeight, TradeCard.CHART_RADIUS),
    )
    if (chart != null) {
        // The width is always filled; the height follows the screenshot.
        val drawn = chart.height * plateWidth / chart.width
        val visible = minOf(drawn, slotHeight)
        val sourceHeight = visible * chart.width / plateWidth
        val sourceTop = (chart.height - sourceHeight) / 2f
        val destTop = imageTop + maxOf(0f, (slotHeight - visible) / 2f)
        // A source rectangle is whole pixels: Canvas has no drawBitmap with a RectF
        // source, so the sub-pixel top is rounded here and the destination keeps the
        // exact float height.
        val source = Rect(
            0,
            sourceTop.roundToInt().coerceIn(0, chart.height),
            chart.width,
            (sourceTop + sourceHeight).roundToInt().coerceIn(0, chart.height),
        )
        canvas.drawBitmap(
            chart,
            source,
            RectF(plateLeft, destTop, plateLeft + plateWidth, destTop + visible),
            Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG),
        )
        chart.recycle()
    } else {
        painter.text(
            "NO CHART ATTACHED", plateLeft + plateWidth / 2f, imageTop + slotHeight / 2f - 8f, 12f,
            tracking = 1.6f, align = Paint.Align.CENTER, color = colors.chartEmpty,
        )
    }
    canvas.restore()

    // 6 — footer
    if (model.name.isNotEmpty()) {
        painter.text(
            model.name, TradeCard.RIGHT, TradeCard.FOOTER_TOP, 20f, CardPainter.Family.SERIF, 700, colors.ink,
            align = Paint.Align.RIGHT, maxWidth = 460f, minSize = 12f,
        )
    } else {
        painter.text("TRADE DOSSIER", TradeCard.RIGHT, TradeCard.FOOTER_TOP, 13f, tracking = 1.8f, color = colors.muted, align = Paint.Align.RIGHT)
    }
    return bitmap
}

/** Bundled artwork (`asset://remote/…`), a stored journal image, a data URL or a link. */
private fun loadTradeImage(context: Context, source: String): Bitmap? = if (source.startsWith("asset://")) {
    runCatching {
        context.assets.open(source.removePrefix("asset://")).use { android.graphics.BitmapFactory.decodeStream(it) }
    }.getOrNull()
} else {
    decodeJournalImage(source)
}

@Composable
fun JournalShareDialog(
    trade: TradeEntity,
    onDismiss: () -> Unit,
) {
    val palette = Dossier.colors
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val bento = Dossier.bentoMode
    val b = Dossier.bento
    // Bento's selected controls are outlined in lime; the sheet eyebrow stays rose.
    val selectedInk = if (bento) b.accent else palette.red
    val sources = remember(trade.id, trade.imagesJson, trade.imagePath) {
        journalImages(trade).filterNotNull().distinctBy { it.src }
    }
    val presets = remember(context) {
        org.json.JSONObject(context.assets.open("remote/share-presets.json").bufferedReader().use { it.readText() })
    }
    val artworks = presets.getJSONArray("artwork")
    var selectedArtwork by remember(trade.id) {
        mutableStateOf("asset://remote" + artworks.getJSONObject(0).getString("src"))
    }
    var selectedChart by remember(trade.id) { mutableStateOf(sources.firstOrNull()?.src.orEmpty()) }
    var displayName by remember(trade.id) { mutableStateOf("") }
    var theme by remember(trade.id) { mutableStateOf(TradeCard.DEFAULT_THEME) }
    // Which journal blocks the card prints is the trader's call, remembered on
    // the device: a clean chart-and-result card stays clean next time.
    val sectionPrefs = remember(context) { context.getSharedPreferences("share_card_sections", Context.MODE_PRIVATE) }
    var sections by remember { mutableStateOf(TradeCardSections.decode(sectionPrefs.getString("sections", null))) }
    var saving by remember(trade.id) { mutableStateOf(false) }
    var savedMessage by remember(trade.id) { mutableStateOf("") }
    var rendered by remember(trade.id) { mutableStateOf<Bitmap?>(null) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    val chartRef = sources.firstOrNull { it.src == selectedChart }
    val chartTimeframe = chartRef?.let { ref ->
        TradeCard.chartSlots.getOrNull(ref.slot ?: sources.indexOf(ref))
    }.orEmpty()
    val chartCaption = chartRef?.caption.orEmpty()

    LaunchedEffect(trade, displayName, selectedArtwork, selectedChart, theme, sections) {
        rendered = null
        error = null
        kotlinx.coroutines.delay(100) // Coalesce typing before decoding/drawing a new preview.
        try {
            rendered = withContext(Dispatchers.IO) {
                renderTradeCard(
                    context = context,
                    trade = trade,
                    name = displayName,
                    artworkSrc = selectedArtwork,
                    chartSrc = selectedChart,
                    timeframe = chartTimeframe,
                    chartLabel = chartCaption,
                    theme = theme,
                    sections = sections,
                )
            }
        } catch (cancel: kotlinx.coroutines.CancellationException) {
            throw cancel
        } catch (failure: Exception) {
            error = failure.message ?: "Could not prepare card"
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = true),
    ) {
        Column(
            Modifier.fillMaxSize().background(palette.bg).verticalScroll(rememberScrollState())
                .padding(horizontal = 18.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    MonoLabel("JOURNAL / SHARE RESULT", if (bento) b.rose else palette.red)
                    Text(
                        "Trade card",
                        fontFamily = if (bento) Dossier.fonts.spaceGrotesk else Dossier.fonts.fraunces,
                        fontSize = if (bento) 34.sp else 23.sp,
                        fontWeight = if (bento) FontWeight.Bold else null,
                        letterSpacing = if (bento) (-1.2).sp else androidx.compose.ui.unit.TextUnit.Unspecified,
                        color = palette.bone,
                    )
                }
                if (bento) {
                    BentoCornerClose(onDismiss)
                } else {
                    IconButton(onClick = onDismiss) { BentoIcon(Icons.Filled.Close, "Close", tint = palette.muted) }
                }
            }
            rendered?.let { bitmap ->
                // The whole card, never half of it. Filling the width made a 1200×934
                // card taller than the screen, so its bottom edge — the last line of the
                // chart and the footer — sat below the fold and the preview had to be
                // scrolled to be believed. It is capped to the room the dialog has and
                // keeps its frame, so the card is always seen entire.
                val cap = (LocalConfiguration.current.screenHeightDp * TradeCard.PREVIEW_SHARE).dp
                val frame = if (bento) {
                    Modifier
                        .clip(Dossier.corner(24.dp))
                        .background(b.surface)
                        .border(1.dp, b.hairline, Dossier.corner(24.dp))
                        .padding(14.dp)
                } else {
                    Modifier
                }
                Box(Modifier.fillMaxWidth().then(frame), contentAlignment = Alignment.Center) {
                    Image(
                        bitmap = bitmap.asImageBitmap(),
                        contentDescription = "Preview of the trade card",
                        contentScale = ContentScale.Fit,
                        modifier = Modifier
                            .heightIn(max = cap)
                            .aspectRatio(TradeCard.WIDTH / TradeCard.HEIGHT.toFloat())
                            .clip(Dossier.corner(10.dp))
                            .border(1.dp, palette.line, Dossier.corner(10.dp)),
                    )
                }
            } ?: Box(Modifier.fillMaxWidth().height(260.dp), contentAlignment = Alignment.Center) {
                Text("Preparing preview…", color = palette.muted)
            }
            DossierTextField(
                value = displayName,
                onValueChange = { displayName = it },
                label = "Name on card · optional",
                placeholder = "Your name or handle",
            )
            // One numbered, tinted card per group in Bento — the same language the
            // trade editor groups its fields in — and the classic flat labels where
            // the sheet is classic.
            val toggleSection: (String) -> Unit = { id ->
                sections = sections.toggled(id)
                sectionPrefs.edit().putString("sections", sections.encode()).apply()
            }
            val artworkGroup = @Composable {
                ShareArtworkPicker(artworks, selectedArtwork, selectedInk) { selectedArtwork = it }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (bento) {
                        BentoChoiceChip("No artwork", selectedArtwork.isBlank(), selectedInk) { selectedArtwork = "" }
                    } else {
                        DossierButton("No artwork", { selectedArtwork = "" }, variant = ButtonVariant.GHOST)
                    }
                }
            }
            val chartGroup = @Composable {
                Row(
                    Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    sources.forEachIndexed { index, image ->
                        val selected = image.src == selectedChart
                        val slotLabel = when (image.slot ?: index) {
                            0 -> "01 – 1MIN chart"
                            1 -> "02 – 15MIN chart"
                            2 -> "03 – 1H chart"
                            else -> "JOURNAL IMAGE ${index + 1}"
                        }
                        if (bento) {
                            BentoChoiceChip(slotLabel, selected, selectedInk) { selectedChart = image.src }
                        } else {
                            Box(
                                Modifier.clip(Dossier.corner(7.dp))
                                    .background(palette.panel)
                                    .border(1.dp, if (selected) palette.red else palette.line, Dossier.corner(7.dp))
                                    .clickable { selectedChart = image.src }
                                    .padding(horizontal = 10.dp, vertical = 8.dp),
                            ) {
                                Text(
                                    slotLabel, color = if (selected) palette.bone else palette.muted,
                                    fontFamily = Dossier.fonts.jetbrainsMono, fontSize = 10.sp, maxLines = 1,
                                )
                            }
                        }
                    }
                    if (bento) {
                        BentoChoiceChip("No chart", selectedChart.isBlank(), selectedInk) { selectedChart = "" }
                    } else {
                        DossierButton("No chart", { selectedChart = "" }, variant = ButtonVariant.GHOST)
                    }
                }
            }
            // The stock changes paper and ink together; the chart is always printed whole.
            val stockGroup = @Composable {
                Row(
                    Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    TradeCard.themes.forEach { stock ->
                        if (bento) {
                            BentoStockChip(stock, theme == stock.id, selectedInk) { theme = stock.id }
                        } else {
                            TradeCardChip(stock.label.uppercase(Locale.ROOT), theme == stock.id) { theme = stock.id }
                        }
                    }
                }
            }
            val sectionsGroup = @Composable {
                Row(
                    Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    tradeCardSectionChoices.forEach { (id, choiceLabel) ->
                        val on = sections.isOn(id)
                        if (bento) {
                            BentoChoiceChip(choiceLabel, on, selectedInk) { toggleSection(id) }
                        } else {
                            TradeCardChip(choiceLabel.uppercase(Locale.ROOT), on) { toggleSection(id) }
                        }
                    }
                }
            }
            if (bento) {
                BentoGradientCard(BentoTone.VIOLET, "01", "image", "Ink artwork · right side") { artworkGroup() }
                BentoGradientCard(BentoTone.TEAL, "02", "candles", "Journal chart · bottom") { chartGroup() }
                BentoGradientCard(BentoTone.RUST, "03", "palette", "Card stock") { stockGroup() }
                BentoGradientCard(BentoTone.INK, "04", "dossierNote", "Card sections · printed on the card") { sectionsGroup() }
            } else {
                MonoLabel("INK ARTWORK · RIGHT SIDE", palette.dim)
                artworkGroup()
                MonoLabel("JOURNAL CHART · BOTTOM", palette.dim)
                chartGroup()
                MonoLabel("CARD STOCK", palette.dim)
                stockGroup()
                MonoLabel("CARD SECTIONS · PRINTED ON THE CARD", palette.dim)
                sectionsGroup()
            }
            Text(
                "Date, pair, result, PnL, strategies, tags and notes come from the journal. " +
                    "Artwork is bundled offline. Sharing never changes the trade.",
                fontFamily = if (bento) Dossier.fonts.jetbrainsMono else Dossier.fonts.inter,
                fontSize = 11.sp, lineHeight = 18.sp, color = palette.dim,
            )
            error?.let { Text(it, color = palette.red, fontSize = 12.sp) }
            savedMessage.takeIf { it.isNotEmpty() }?.let {
                Text(it, color = palette.up, fontSize = 12.sp, fontFamily = Dossier.fonts.inter)
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                DossierButton(
                    text = if (busy) "Preparing…" else "Share PNG",
                    onClick = {
                        val image = rendered ?: return@DossierButton
                        scope.launch {
                            busy = true
                            error = null
                            savedMessage = ""
                            runCatching {
                                val uri = withContext(Dispatchers.IO) { writeShareImage(context, image) }
                                val send = Intent(Intent.ACTION_SEND).apply {
                                    type = "image/png"
                                    putExtra(Intent.EXTRA_STREAM, uri)
                                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                }
                                context.startActivity(Intent.createChooser(send, "Share trade result"))
                            }.onFailure { error = it.message ?: "Could not share the image" }
                            busy = false
                        }
                    },
                    enabled = !busy && rendered != null,
                    leadingIcon = Icons.Filled.Share,
                    modifier = Modifier.weight(1f),
                )
                // Saving is not sharing: the card lands in the phone's gallery so it can
                // be posted from any app, at any time, without the share sheet.
                DossierButton(
                    text = if (saving) "Saving…" else "Save image",
                    onClick = {
                        val image = rendered ?: return@DossierButton
                        scope.launch {
                            saving = true
                            error = null
                            savedMessage = ""
                            runCatching {
                                savedMessage = withContext(Dispatchers.IO) { saveShareImage(context, image) }
                            }.onFailure { error = it.message ?: "Could not save the image" }
                            saving = false
                        }
                    },
                    enabled = !saving && rendered != null,
                    variant = ButtonVariant.GHOST,
                    leadingIcon = Icons.Filled.FileDownload,
                    modifier = Modifier.weight(1f),
                )
            }
            Spacer(Modifier.height(12.dp))
        }
    }
}

@Composable
private fun BentoChoiceChip(label: String, selected: Boolean, accent: Color, onClick: () -> Unit) {
    val b = Dossier.bento
    val shape = Dossier.corner(999.dp)
    Box(
        Modifier
            .heightIn(min = 46.dp)
            .clip(shape)
            .background(b.surface)
            .border(if (selected) 2.dp else 1.dp, if (selected) accent else b.hairline, shape)
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 11.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            label,
            fontFamily = Dossier.fonts.jetbrainsMono,
            fontWeight = FontWeight.Bold,
            fontSize = 11.sp,
            color = if (selected) accent else b.ink,
            maxLines = 1,
        )
    }
}

@Composable
private fun BentoStockChip(stock: CardTheme, selected: Boolean, accent: Color, onClick: () -> Unit) {
    val b = Dossier.bento
    val shape = Dossier.corner(999.dp)
    Row(
        Modifier
            .heightIn(min = 46.dp)
            .clip(shape)
            .background(b.surface)
            .border(if (selected) 2.dp else 1.dp, if (selected) accent else b.hairline, shape)
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(9.dp),
    ) {
        Box(
            Modifier
                .size(14.dp)
                .clip(Dossier.corner(999.dp))
                .background(Color(stock.card))
                .border(1.dp, b.hairline, Dossier.corner(999.dp)),
        )
        Text(
            stock.label,
            fontFamily = Dossier.fonts.jetbrainsMono,
            fontWeight = FontWeight.Bold,
            fontSize = 11.sp,
            color = if (selected) accent else b.ink,
            maxLines = 1,
        )
    }
}

@Composable
private fun TradeCardChip(label: String, selected: Boolean, onClick: () -> Unit) {
    val palette = Dossier.colors
    Box(
        Modifier.clip(Dossier.corner(7.dp))
            .background(palette.panel)
            .border(1.dp, if (selected) palette.red else palette.line, Dossier.corner(7.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 8.dp),
    ) {
        Text(
            label, color = if (selected) palette.bone else palette.muted,
            fontFamily = Dossier.fonts.jetbrainsMono, fontSize = 10.sp, maxLines = 1,
        )
    }
}

/**
 * Saves the card into the phone's gallery and returns the line shown in the dialog.
 *
 * On Android 10+ this is MediaStore with `IS_PENDING`, so the file appears in
 * Pictures/Yildirim the moment it is complete and needs no permission. Older
 * phones have no scoped storage, so the card goes to the app's own Pictures folder —
 * still saved, still shareable, and no storage permission is ever asked for.
 */
private fun saveShareImage(context: Context, bitmap: Bitmap): String {
    val name = "trade-card-${System.currentTimeMillis()}.png"
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, name)
            put(MediaStore.Images.Media.MIME_TYPE, "image/png")
            put(MediaStore.Images.Media.RELATIVE_PATH, Environment.DIRECTORY_PICTURES + "/Yildirim")
            put(MediaStore.Images.Media.IS_PENDING, 1)
        }
        val resolver = context.contentResolver
        val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
            ?: error("Could not open the gallery")
        resolver.openOutputStream(uri)?.use { stream ->
            check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, stream)) { "Could not encode PNG" }
        } ?: error("Could not write the image")
        resolver.update(uri, ContentValues().apply { put(MediaStore.Images.Media.IS_PENDING, 0) }, null, null)
        return "Saved to Pictures/Yildirim"
    }
    val folder = context.getExternalFilesDir(Environment.DIRECTORY_PICTURES) ?: context.filesDir
    val file = File(folder, name)
    file.parentFile?.mkdirs()
    file.outputStream().use { stream ->
        check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, stream)) { "Could not encode PNG" }
    }
    return "Saved to ${file.parentFile?.name ?: "the app folder"}/$name"
}

private fun writeShareImage(context: Context, bitmap: Bitmap): Uri {
    val folder = File(context.cacheDir, "share_cards").apply { mkdirs() }
    val file = File(folder, "trade-card-${System.currentTimeMillis()}.png")
    file.outputStream().use { stream ->
        check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, stream)) { "Could not encode PNG" }
    }
    return FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
}

/**
 * The artwork catalog as one row you swipe, not a grid that keeps growing: every
 * tile is the same size, so a tall piece can never stretch the dialog or push the
 * next one off the screen.
 */
@Composable
private fun ShareArtworkPicker(items: org.json.JSONArray, selected: String, accent: Color, onSelect: (String) -> Unit) {
    val palette = Dossier.colors
    val context = LocalContext.current
    Row(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        (0 until items.length()).forEach { index ->
            val item = items.getJSONObject(index)
            val source = "asset://remote" + item.getString("src")
            val label = item.getString("label")
            val thumb = remember(source) {
                context.assets.open(source.removePrefix("asset://")).use {
                    android.graphics.BitmapFactory.decodeStream(it, null, android.graphics.BitmapFactory.Options().apply { inSampleSize = 4 })
                }
            }
            Column(
                Modifier.width(92.dp).clip(Dossier.corner(12.dp))
                    .border(if (source == selected) 2.dp else 1.dp, if (source == selected) accent else palette.line, Dossier.corner(12.dp))
                    .clickable { onSelect(source) }.padding(if (source == selected) 5.dp else 6.dp),
            ) {
                thumb?.let {
                    Image(
                        it.asImageBitmap(), label,
                        Modifier.fillMaxWidth().height(72.dp).clip(Dossier.corner(6.dp)),
                        contentScale = ContentScale.Crop,
                    )
                }
                Text(label, fontSize = 9.sp, color = if (source == selected) accent else palette.bone, maxLines = 1)
            }
        }
    }
}
