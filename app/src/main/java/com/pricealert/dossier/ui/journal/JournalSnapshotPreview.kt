package com.pricealert.dossier.ui.journal

import android.content.Context
import android.graphics.BitmapFactory
import android.util.Log
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import com.pricealert.dossier.data.local.Candle
import com.pricealert.dossier.journal.JournalChartRenderer
import com.pricealert.dossier.journal.JournalChartStyle
import com.pricealert.dossier.ui.markets.ChartDrawing
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

/**
 * The SNAPSHOT box of the send sheet.
 *
 * It used to be one `produceState` keyed on the sheet's `candles`. On a live
 * chart that list is a new one on every tick — the last bar's close moved — so
 * the producer was cancelled and restarted several times a second and never
 * reached the line that sets the picture: the box read "Rendering…" for as long
 * as the market was open. The same key restarted it on every revealed bar of a
 * replay that was left playing.
 *
 * Two rules replace it:
 *
 *  1. **A tick restarts nothing.** The preview is the chart as it stood when the
 *     sheet opened. If the window snapshot is unavailable, it is redrawn only
 *     for a different chart, drawing set or user-selected palette — see
 *     [SnapshotPreviewKey].
 *  2. **The fallback is self-contained.** It uses the current chart colors and
 *     never boots a second chart with a different viewport or settings.
 *
 * The fallback PNG is a by-product: it is decoded and deleted in the same
 * breath, so a sheet that is closed mid-render leaves no orphan file.
 */
internal data class SnapshotPreview(
    /** The picture on screen; null while there is none. */
    val image: ImageBitmap? = null,
    /**
     * False while a pass is still running. A settled preview without an image
     * has nothing to draw — that is a different message from "Rendering…".
     */
    val settled: Boolean = false,
)

/**
 * Everything that restarts the preview — and, deliberately, nothing a live tick
 * changes. The candles are represented only by whether there are enough of them
 * to draw, so a chart that was still loading when the sheet opened gets its
 * picture when the bars arrive.
 */
internal data class SnapshotPreviewKey(
    val symbol: String,
    val timeframeLabel: String,
    val replay: Boolean,
    val drawable: Boolean,
    val drawings: List<ChartDrawing>,
    val style: JournalChartStyle,
)

internal fun snapshotPreviewKey(
    symbol: String,
    timeframeLabel: String,
    candles: List<Candle>,
    drawings: List<ChartDrawing>,
    replay: Boolean,
    style: JournalChartStyle = JournalChartStyle(),
): SnapshotPreviewKey = SnapshotPreviewKey(
    symbol = symbol,
    timeframeLabel = timeframeLabel,
    replay = replay,
    drawable = candles.size >= MIN_DRAWABLE_BARS,
    drawings = drawings,
    style = style,
)

/**
 * The styled fallback preview for the chart the sheet was opened on.
 */
@Composable
internal fun rememberSnapshotPreview(
    context: Context,
    symbol: String,
    timeframeLabel: String,
    candles: List<Candle>,
    drawings: List<ChartDrawing>,
    replay: Boolean,
    style: JournalChartStyle = JournalChartStyle(),
): SnapshotPreview {
    val key = snapshotPreviewKey(symbol, timeframeLabel, candles, drawings, replay, style)
    // A redraw keeps the old picture up until the new one is ready.
    var image by remember { mutableStateOf<ImageBitmap?>(null) }
    // The key whose pass has finished. Comparing it with the current one makes a
    // restart read as "still drawing" in the very composition that caused it.
    var settledFor by remember { mutableStateOf<SnapshotPreviewKey?>(null) }
    // The effect reads `candles` as they are when it starts; they are not a key.
    LaunchedEffect(key) {
        settledFor = null
        val shown = renderSnapshotPreview(context, symbol, timeframeLabel, candles, drawings, style) { image = it }
        if (!shown) image = null
        settledFor = key
    }
    return SnapshotPreview(image = image, settled = settledFor == key)
}

/**
 * One styled fallback pass. The preferred image is the actual chart-window
 * crop supplied by the caller; this path runs only if that capture failed.
 *
 * @return whether anything was shown; false means the chart cannot be drawn.
 */
internal suspend fun renderSnapshotPreview(
    context: Context,
    symbol: String,
    timeframeLabel: String,
    candles: List<Candle>,
    drawings: List<ChartDrawing>,
    style: JournalChartStyle,
    show: (ImageBitmap) -> Unit,
): Boolean {
    val image = attempt("native") { nativePreview(context, candles, drawings, symbol, timeframeLabel, style) }
        ?: return false
    show(image)
    return true
}

/**
 * A failed fallback has no picture. It must not take the sheet down with it;
 * rendering errors are logged and the send can still file the note and trade data.
 */
private suspend fun attempt(source: String, block: suspend () -> ImageBitmap?): ImageBitmap? {
    val image = try {
        block()
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (error: Exception) {
        Log.w(TAG, "journal preview: the $source picture failed", error)
        null
    }
    // `withContext` hands a result that was ready early straight back, cancelled
    // caller or not. A pass that has been superseded must not put its picture
    // over the newer one, so it stops here.
    currentCoroutineContext().ensureActive()
    return image
}

private suspend fun nativePreview(
    context: Context,
    candles: List<Candle>,
    drawings: List<ChartDrawing>,
    symbol: String,
    timeframeLabel: String,
    style: JournalChartStyle,
): ImageBitmap? = withContext(Dispatchers.IO) {
    // Rendered, decoded and deleted without a suspension point in between: a
    // cancelled pass cannot leave the file behind.
    JournalChartRenderer.render(
        context = context,
        candles = candles,
        drawings = drawings,
        symbol = symbol,
        timeframeLabel = timeframeLabel,
        style = style,
    )?.let(::decodeAndDiscard)
}

private fun decodeAndDiscard(path: String): ImageBitmap? =
    try {
        runCatching { BitmapFactory.decodeFile(path)?.asImageBitmap() }.getOrNull()
    } finally {
        JournalChartRenderer.discard(path)
    }

/** [JournalChartRenderer.render] draws nothing with fewer bars than this. */
private const val MIN_DRAWABLE_BARS = 2
private const val TAG = "Yildirim"
