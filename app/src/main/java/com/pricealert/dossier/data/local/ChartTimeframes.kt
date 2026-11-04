package com.pricealert.dossier.data.local

/**
 * The one list of chart timeframes.
 *
 * The phone's rail and the web dashboard's dropdown must offer the same thing —
 * they drive one shared chart feed, so a timeframe only the browser knows about
 * leaves the phone showing candles for an interval none of its chips can
 * highlight (and, before [barMs] covered them, without a bar-close countdown).
 *
 * This file is the single source of truth for both: `MarketsScreen.kt` builds its
 * rail from [all] and `FeatureRoutes.kt` serves [all] to the dashboard.
 *
 * [barMs] is the nominal bar duration used by the countdown clock. `1D` is 0 on
 * purpose: a daily candle's timestamp does not identify the exchange session
 * close, so there is no honest countdown for it.
 */
enum class ChartTimeframe(val value: String, val label: String, val barMs: Long) {
    S1("1S", "1S", 1_000L),
    S5("5S", "5S", 5_000L),
    S10("10S", "10S", 10_000L),
    M1("1", "1M", 60_000L),
    M2("2", "2M", 120_000L),
    M3("3", "3M", 180_000L),
    M5("5", "5M", 300_000L),
    M10("10M", "10M", 600_000L),
    M15("15", "15M", 900_000L),
    M30("30", "30M", 1_800_000L),
    M45("45M", "45M", 2_700_000L),
    H1("1H", "1H", 3_600_000L),
    H2("2H", "2H", 7_200_000L),
    H3("3H", "3H", 10_800_000L),
    H4("4H", "4H", 14_400_000L),
    H5("5H", "5H", 18_000_000L),
    D1("1D", "1D", 0L),
    ;

    companion object {
        /** Everything the feed speaks, in the order both surfaces show it. */
        val all: List<ChartTimeframe> = entries

        /** The wire values as `(resolution, label)` pairs for the JSON routes. */
        val pairs: List<Pair<String, String>> = entries.map { it.value to it.label }

        fun of(value: String?): ChartTimeframe? = entries.firstOrNull { it.value.equals(value, ignoreCase = true) }

        /** Falls back to the raw code so an unknown interval is still visible. */
        fun label(value: String): String = of(value)?.label ?: value

        /** 0 disables the bar-close countdown (daily, or an interval we do not know). */
        fun barMillis(value: String): Long = of(value)?.barMs ?: 0L

        fun isSupported(value: String): Boolean = of(value) != null

        /**
         * What TradingView's chart socket is actually sent. The app's own codes keep
         * the labels people read (`1H`, `10M`), but on the wire `M` means *month*
         * (`10M` = ten months) and `1H` is not a documented resolution, so those
         * timeframes could come back empty. Plain minutes (`60`, `240`, `10`) are
         * understood everywhere; seconds (`1S`) and `1D` already are.
         */
        fun wire(value: String): String = when (value.uppercase()) {
            "10M" -> "10"
            "45M" -> "45"
            "1H" -> "60"
            "2H" -> "120"
            "3H" -> "180"
            "4H" -> "240"
            "5H" -> "60" // built from five 1H bars, see aggregateFactor
            else -> value
        }

        /** 1, 5 or 10 for the second timeframes, which TradingView does not serve; 0 for everything else. */
        fun seconds(value: String): Int = when (value.uppercase()) {
            "1S" -> 1
            "5S" -> 5
            "10S" -> 10
            else -> 0
        }

        /** How many fetched bars make one bar of [value]: 5H is five 1H bars, the rest are 1. */
        fun aggregateFactor(value: String): Int = if (value.equals("5H", ignoreCase = true)) 5 else 1

        /** Timeframes a new split pane is seeded with, lowest to highest. */
        private val LADDER = listOf("1", "5", "15", "1H", "4H", "1D")

        /** The timeframe [steps] rungs above [value] (clamped), for multi-timeframe panes. */
        fun above(value: String, steps: Int): String {
            // 1D has barMs 0 on purpose (no countdown), so give it a real length here.
            fun length(code: String) = of(code)?.barMs?.takeIf { it > 0 } ?: 86_400_000L
            val own = length(value)
            val start = LADDER.indexOfLast { length(it) <= own }.coerceAtLeast(0)
            return LADDER[(start + steps).coerceAtMost(LADDER.lastIndex)]
        }
    }
}
