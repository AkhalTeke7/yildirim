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
import com.pricealert.dossier.journal.JournalWebExporter
import com.pricealert.dossier.ui.markets.ChartDrawing
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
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
 *     sheet opened, the same as the web sheet's. It is redrawn only for what the
 *     trader would call a different picture — see [SnapshotPreviewKey].
 *  2. **The picture that is always available goes up first.** The native
 *     renderer needs no server and takes a fraction of a second; the web capture
 *     boots a whole page and can take its full timeout before admitting it has
 *     nothing. So the native picture is shown at once and the web one replaces it
 *     if and when it arrives.
 *
 * The PNGs the two sources write are by-products here. Each is decoded and
 * deleted in the same breath, so a sheet that is closed mid-render leaves
 * nothing in `files/journal/`.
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
)

internal fun snapshotPreviewKey(
    symbol: String,
    timeframeLabel: String,
    candles: List<Candle>,
    drawings: List<ChartDrawing>,
    replay: Boolean,
): SnapshotPreviewKey = SnapshotPreviewKey(
    symbol = symbol,
    timeframeLabel = timeframeLabel,
    replay = replay,
    drawable = candles.size >= MIN_DRAWABLE_BARS,
    drawings = drawings,
)

/**
 * The preview for the chart the sheet was opened on. [replay] keeps the web
 * capture out of it: the loopback page paints the live feed, never the replay
 * tape.
 */
@Composable
internal fun rememberSnapshotPreview(
    context: Context,
    symbol: String,
    timeframeLabel: String,
    candles: List<Candle>,
    drawings: List<ChartDrawing>,
    replay: Boolean,
): SnapshotPreview {
    val key = snapshotPreviewKey(symbol, timeframeLabel, candles, drawings, replay)
    // A redraw keeps the old picture up until the new one is ready.
    var image by remember { mutableStateOf<ImageBitmap?>(null) }
    // The key whose pass has finished. Comparing it with the current one makes a
    // restart read as "still drawing" in the very composition that caused it.
    var settledFor by remember { mutableStateOf<SnapshotPreviewKey?>(null) }
    // The effect reads `candles` as they are when it starts; they are not a key.
    LaunchedEffect(key) {
        settledFor = null
        val shown = renderSnapshotPreview(context, symbol, timeframeLabel, candles, drawings, replay) { image = it }
        if (!shown) image = null
        settledFor = key
    }
    return SnapshotPreview(image = image, settled = settledFor == key)
}

/**
 * One pass: the native picture, then — on a live chart — the web's own.
 * [show] is called once per picture, in that order.
 *
 * @return whether anything was shown; false means the chart cannot be drawn.
 */
internal suspend fun renderSnapshotPreview(
    context: Context,
    symbol: String,
    timeframeLabel: String,
    candles: List<Candle>,
    drawings: List<ChartDrawing>,
    replay: Boolean,
    show: (ImageBitmap) -> Unit,
): Boolean {
    var shown = false
    attempt("native") { nativePreview(context, candles, drawings, symbol, timeframeLabel) }?.let { image ->
        show(image)
        shown = true
    }
    if (!replay) {
        attempt("web") { webPreview(context) }?.let { image ->
            show(image)
            shown = true
        }
    }
    return shown
}

/**
 * A source that fails has no picture. It must not take the sheet down with it:
 * the web capture builds a `WebView`, and that constructor throws on a device
 * whose WebView package is missing or being updated.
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
): ImageBitmap? = withContext(Dispatchers.IO) {
    // Rendered, decoded and deleted without a suspension point in between: a
    // cancelled pass cannot leave the file behind.
    JournalChartRenderer.render(
        context = context,
        candles = candles,
        drawings = drawings,
        symbol = symbol,
        timeframeLabel = timeframeLabel,
    )?.let(::decodeAndDiscard)
}

private suspend fun webPreview(context: Context): ImageBitmap? {
    val path = JournalWebExporter.capture(context) ?: return null
    // The file exists now. Decode and delete it even if the sheet was closed
    // while the page was painting.
    return withContext(NonCancellable + Dispatchers.IO) { decodeAndDiscard(path) }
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
