package com.pricealert.dossier.data.journal

import android.graphics.Bitmap
import android.graphics.BitmapFactory

/** Keep thumbnails cheap; full-screen/storage decodes retain chart text and candle edges. */
internal const val JOURNAL_PREVIEW_DIMENSION = 1280
internal const val JOURNAL_DETAIL_DIMENSION = 4096 // At most ~64 MiB for one ARGB bitmap.

internal fun journalImageSampleSize(width: Int, height: Int, maxDimension: Int): Int {
    require(width > 0 && height > 0 && maxDimension in 1..JOURNAL_DETAIL_DIMENSION)
    var sample = 1
    val largest = maxOf(width, height).toLong()
    while ((largest + sample - 1) / sample > maxDimension) sample *= 2
    return sample
}

internal fun journalImageDecodeOptions(width: Int, height: Int, maxDimension: Int): BitmapFactory.Options =
    BitmapFactory.Options().apply {
        inSampleSize = journalImageSampleSize(width, height, maxDimension)
        inPreferredConfig = if (maxDimension > JOURNAL_PREVIEW_DIMENSION) Bitmap.Config.ARGB_8888 else Bitmap.Config.RGB_565
    }
