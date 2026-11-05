package com.pricealert.dossier.backtest

/** The extracted aggregation harness only needs the bucket helpers. */
object ReplayClock {
    const val MINUTE_MS = 60_000L
    const val OFFSET_MS = 5 * 60 * MINUTE_MS
    const val MAX_MINUTES = 24 * 60
    val SUPPORTED_MINUTES: Set<Int> = setOf(1, 2, 3, 5, 10, 15, 30, 45, 60, 120, 180, 240, 300, MAX_MINUTES)
    fun normalize(minutes: Int): Int = if (minutes in SUPPORTED_MINUTES) minutes else 1
    fun duration(minutes: Int): Long = normalize(minutes) * MINUTE_MS
    fun bucketStart(time: Long, minutes: Int): Long {
        val span = duration(minutes)
        return Math.floorDiv(time - OFFSET_MS, span) * span + OFFSET_MS
    }
    fun bucketEnd(time: Long, minutes: Int): Long = bucketStart(time, minutes) + duration(minutes)
}
