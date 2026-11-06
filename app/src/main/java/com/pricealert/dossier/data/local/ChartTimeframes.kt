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
 * [barMs] is the nominal bar duration used by the countdown clock on the phone
 * and sent to the browser with every chart snapshot. Every intraday timeframe
 * has a duration; `1D` is 0 on purpose because a daily candle's timestamp does
 * not identify the exchange session close, so there is no honest countdown.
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
        /** Every chart timeframe, in the order both surfaces show it. */
        val all: List<ChartTimeframe> = entries

        /** The wire values as `(resolution, label)` pairs for the JSON routes. */
        val pairs: List<Pair<String, String>> = entries.map { it.value to it.label }

        fun of(value: String?): ChartTimeframe? = entries.firstOrNull { it.value.equals(value, ignoreCase = true) }

        /** Falls back to the raw code so an unknown interval is still visible. */
        fun label(value: String): String = of(value)?.label ?: value

        /** 0 disables the bar-close countdown (daily, or an interval we do not know). */
        fun barMillis(value: String): Long = of(value)?.barMs ?: 0L

        fun isSupported(value: String): Boolean = of(value) != null
    }
}
