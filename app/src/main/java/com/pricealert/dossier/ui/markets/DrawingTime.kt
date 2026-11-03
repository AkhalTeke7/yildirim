package com.pricealert.dossier.ui.markets

import kotlin.math.floor
import kotlin.math.roundToLong

/** Maps a fractional candle index to UTC milliseconds, including empty space. */
internal fun drawingTimeAtIndex(size: Int, timeAt: (Int) -> Long, index: Double, intervalMs: Long): Long {
    require(size >= 2)
    val last = size - 1
    val firstStep = if (intervalMs > 0L) intervalMs else (timeAt(1) - timeAt(0)).coerceAtLeast(1L)
    val lastStep = if (intervalMs > 0L) intervalMs else (timeAt(last) - timeAt(last - 1)).coerceAtLeast(1L)
    return when {
        index < 0.0 -> timeAt(0) + (index * firstStep).roundToLong()
        index >= last -> timeAt(last) + ((index - last) * lastStep).roundToLong()
        else -> {
            val i = floor(index).toInt()
            timeAt(i) + ((timeAt(i + 1) - timeAt(i)) * (index - i)).roundToLong()
        }
    }
}
