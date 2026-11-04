package com.pricealert.dossier.ui.markets

private fun near(actual: Double?, expected: Double) {
    check(actual != null && kotlin.math.abs(actual - expected) < 1e-9) { "expected $expected, got $actual" }
}

fun main() {
    val t = LiveCandleTransition(200_000_000)
    t.update(1, 100.0, 0)
    near(t.value(0), 100.0)
    check(!t.running(0))
    t.update(1, 110.0, 0)
    near(t.value(100_000_000), 107.5)
    t.update(1, 90.0, 100_000_000)
    near(t.value(100_000_000), 107.5) // current frame, not the old target
    near(t.value(300_000_000), 90.0)
    check(!t.running(300_000_000))
    t.update(2, 150.0, 301_000_000)
    near(t.value(301_000_000), 150.0) // new candle snaps
    t.update(2, 151.0, 302_000_000, snap = true)
    near(t.value(302_000_000), 151.0)
    t.update(3, 4000.123456, 400_000_000)
    t.update(3, 4000.123556, 400_000_000)
    near(t.value(500_000_000), 4000.123531) // Double precision at large prices
    t.update(3, Double.NaN, 600_000_000)
    check(t.value(600_000_000) == null && !t.running(600_000_000))
    println("OK — native live candle interpolation, retargeting, rollover and precision")
}
