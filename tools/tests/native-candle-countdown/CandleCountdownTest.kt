package com.pricealert.dossier.ui.markets

fun main() {
    check(candleCountdown(1_000_000, 60_000, 1_000_000) == "01:00")
    check(candleCountdown(1_000_000, 60_000, 1_000_001) == "01:00")
    check(candleCountdown(1_000_000, 60_000, 1_001_000) == "00:59")
    check(candleCountdown(1_000_000, 60_000, 1_059_999) == "00:01")
    check(candleCountdown(1_000_000, 60_000, 1_060_000) == null)
    check(candleCountdown(1_000_000, 60_000, 999_999) == null)
    check(candleCountdown(1_000_000, 0, 1_000_000) == null)
    check(candleCountdown(1_000_000, 3_600_000, 1_000_000) == "1:00:00")
    check(candleCountdown(1_000_000, 14_400_000, 1_000_000) == "4:00:00")
    println("OK — native candle clock formatting and expiry")
}
