package com.pricealert.dossier.ui.markets

/** Visual interpolation only. Feed candles, indicator inputs and alerts stay unchanged. */
internal class LiveCandleTransition(private val durationNanos: Long = 220_000_000L) {
    private var barTime: Long? = null
    private var from = 0.0
    private var target = 0.0
    private var started = 0L

    fun reset() { barTime = null }

    fun update(time: Long, close: Double, now: Long, snap: Boolean = false) {
        if (!close.isFinite()) { reset(); return }
        if (snap || barTime != time) {
            barTime = time
            from = close
            target = close
            started = now
        } else if (target != close) {
            from = value(now) ?: close
            target = close
            started = now
        }
    }

    fun value(now: Long): Double? {
        if (barTime == null) return null
        val progress = ((now - started).toDouble() / durationNanos.coerceAtLeast(1)).coerceIn(0.0, 1.0)
        val eased = 1.0 - (1.0 - progress) * (1.0 - progress)
        return from + (target - from) * eased
    }

    fun running(now: Long): Boolean = barTime != null && from != target && now - started < durationNanos
}
