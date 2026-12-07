package com.pricealert.dossier.ui.markets

fun main() {
    check(candleCountdown(1_000_000, 60_000, 1_000_000) == "01:00")
    check(candleCountdown(1_000_000, 60_000, 1_000_001) == "01:00")
    check(candleCountdown(1_000_000, 60_000, 1_001_000) == "00:59")
    check(candleCountdown(1_000_000, 60_000, 1_059_999) == "00:01")
    check(candleCountdown(1_000_000, 60_000, 1_060_000) == null)
    check(candleCountdown(1_000_000, 60_000, 999_999) == null)
    check(candleCountdown(1_000_000, 0, 1_000_000) == null)
    check(candleCountdown(1_000_000, 1_000, 1_000_000) == "00:01")
    check(candleCountdown(1_000_000, 1_000, 1_000_500) == "00:01")
    check(candleCountdown(1_000_000, 1_000, 1_001_000) == null)
    // A future-dated short bar stays hidden but wakes when its timestamp enters
    // the device clock's present; active bars keep ticking on second boundaries.
    check(candleCountdownDelay(1_000_000, 5_000, 999_500) == 500L)
    check(candleCountdownDelay(1_000_000, 5_000, 1_000_000) == 1_000L)
    check(candleCountdownDelay(1_000_000, 5_000, 1_000_250) == 750L)
    check(candleCountdownDelay(1_000_000, 5_000, 1_005_000) == null)
    check(candleCountdownDelay(1_000_000, 0, 1_000_000) == null)
    check(candleCountdown(1_000_000, 3_600_000, 1_000_000) == "1:00:00")
    check(candleCountdown(1_000_000, 14_400_000, 1_000_000) == "4:00:00")

    // Every intraday ChartTimeframe.barMs: the native clock is duration-agnostic,
    // so 2M, 10M, 45M, seconds and multi-hour bars all get a live countdown.
    val intradayBars = listOf(
        1_000L, 5_000L, 10_000L,
        60_000L, 120_000L, 180_000L, 300_000L, 600_000L,
        900_000L, 1_800_000L, 2_700_000L,
        3_600_000L, 7_200_000L, 10_800_000L, 14_400_000L, 18_000_000L,
    )
    intradayBars.forEach { duration ->
        check(candleCountdown(1_000_000, duration, 1_000_000) != null) { "$duration has no clock" }
    }
    println("OK — native candle clock formatting, expiry and every intraday bar duration")
}
