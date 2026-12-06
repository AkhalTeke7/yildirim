package com.pricealert.dossier.ui.markets

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.graphics.Bitmap
import android.graphics.Rect
import android.os.Handler
import android.os.Looper
import android.view.PixelCopy
import android.view.View
import android.view.Window
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.view.drawToBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlin.coroutines.resume
import kotlin.math.ceil
import kotlin.math.floor

/**
 * Captures the chart's actual on-screen bounds, rather than redrawing its bars
 * with a second viewport. The bounds are cropped from the owning window before
 * the journal sheet is shown, so the snapshot is the view the trader just saw.
 */
internal class ChartSnapshotCaptureController {
    private data class CaptureArea(
        val view: View,
        val window: Window?,
        val windowBounds: androidx.compose.ui.geometry.Rect,
        val rootBounds: androidx.compose.ui.geometry.Rect,
    )

    @Volatile
    private var area: CaptureArea? = null

    fun update(
        view: View,
        window: Window?,
        windowBounds: androidx.compose.ui.geometry.Rect,
        rootBounds: androidx.compose.ui.geometry.Rect,
    ) {
        area = CaptureArea(view, window, windowBounds, rootBounds)
    }

    fun clear(view: View) {
        if (area?.view === view) area = null
    }

    suspend fun capture(): Bitmap? = withContext(Dispatchers.Main.immediate) {
        val current = area ?: return@withContext null
        if (current.window != null) {
            captureWindow(current)?.let { return@withContext it }
        }
        drawViewCrop(current)
    }

    /** Freeze the displayed frame now; no permanent file is needed until Send. */
    suspend fun capturePng(): ByteArray? {
        val bitmap = kotlinx.coroutines.withTimeoutOrNull(1200L) { capture() } ?: return null
        return try {
            withContext(Dispatchers.IO) {
                java.io.ByteArrayOutputStream().use { stream ->
                    if (bitmap.compress(Bitmap.CompressFormat.PNG, 100, stream)) stream.toByteArray() else null
                }
            }
        } finally { bitmap.recycle() }
    }

    private suspend fun captureWindow(current: CaptureArea): Bitmap? {
        val window = current.window ?: return null
        val rect = current.windowBounds.toPixelRect(window.decorView.width, window.decorView.height) ?: return null
        val bitmap = runCatching {
            Bitmap.createBitmap(rect.width(), rect.height(), Bitmap.Config.ARGB_8888)
        }.getOrNull() ?: return null
        val handler = Handler(Looper.getMainLooper())
        return suspendCancellableCoroutine { continuation ->
            var finished = false
            continuation.invokeOnCancellation {
                handler.post {
                    if (!finished) {
                        finished = true
                        bitmap.recycle()
                    }
                }
            }
            try {
                PixelCopy.request(window, rect, bitmap, { result ->
                    if (!finished) {
                        finished = true
                        if (continuation.isActive) {
                            if (result == PixelCopy.SUCCESS) continuation.resume(bitmap)
                            else {
                                bitmap.recycle()
                                continuation.resume(null)
                            }
                        } else {
                            bitmap.recycle()
                        }
                    }
                }, handler)
            } catch (_: Exception) {
                if (!finished) {
                    finished = true
                    bitmap.recycle()
                    if (continuation.isActive) continuation.resume(null)
                }
            }
        }
    }

    private fun drawViewCrop(current: CaptureArea): Bitmap? = runCatching {
        val full = current.view.drawToBitmap(Bitmap.Config.ARGB_8888)
        val rect = current.rootBounds.toPixelRect(full.width, full.height)
        if (rect == null) {
            full.recycle()
            return@runCatching null
        }
        if (rect.left == 0 && rect.top == 0 && rect.right == full.width && rect.bottom == full.height) {
            full
        } else {
            Bitmap.createBitmap(full, rect.left, rect.top, rect.width(), rect.height()).also { full.recycle() }
        }
    }.getOrNull()
}

@Composable
internal fun ChartSnapshotCaptureArea(
    controller: ChartSnapshotCaptureController,
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit,
) {
    val view = LocalView.current
    val window = remember(view) { owningWindow(view) }
    DisposableEffect(controller, view) {
        onDispose { controller.clear(view) }
    }
    Box(
        modifier = modifier.onGloballyPositioned { coordinates ->
            controller.update(
                view = view,
                window = window,
                windowBounds = coordinates.boundsInWindow(),
                rootBounds = coordinates.boundsInRoot(),
            )
        },
        content = content,
    )
}

private fun owningWindow(view: View): Window? {
    val dialogRoot = view.parent as? View
    return (view as? DialogWindowProvider)?.window
        ?: (dialogRoot as? DialogWindowProvider)?.window
        ?: view.context.findActivity()?.window
}

private fun Context.findActivity(): Activity? {
    var context: Context? = this
    while (context != null) {
        if (context is Activity) return context
        context = (context as? ContextWrapper)?.baseContext
    }
    return null
}

private fun androidx.compose.ui.geometry.Rect.toPixelRect(width: Int, height: Int): Rect? {
    if (width <= 0 || height <= 0 || !left.isFinite() || !top.isFinite() || !right.isFinite() || !bottom.isFinite()) return null
    val leftPx = floor(left).toInt().coerceIn(0, width)
    val topPx = floor(top).toInt().coerceIn(0, height)
    val rightPx = ceil(right).toInt().coerceIn(0, width)
    val bottomPx = ceil(bottom).toInt().coerceIn(0, height)
    if (rightPx <= leftPx || bottomPx <= topPx) return null
    return Rect(leftPx, topPx, rightPx, bottomPx)
}
