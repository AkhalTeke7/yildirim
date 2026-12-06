package com.pricealert.dossier.backtest

import com.pricealert.dossier.data.local.ChartTimeframe
import java.time.Instant
import java.time.ZoneOffset

/**
 * One clock for both replay surfaces.
 *
 * Dukascopy day files are stored as fixed UTC−5 M1 bars. A replay step is one *displayed*
 * candle: the M1 bars in one fixed UTC−5 bucket of the selected timeframe. All
 * position handling still walks those M1 bars one by one, so a step never looks
 * ahead and intrabar stop/target priority is unchanged.
 */
object ReplayClock {
    const val MINUTE_MS = 60_000L
    const val OFFSET_MS = 5 * 60 * MINUTE_MS
    const val MAX_MINUTES = 24 * 60
    /**
     * Context before the chosen start: one calendar month on both surfaces
     * (the phone prompt and the web panel offer the same three fields).
     */
    const val LOOKBACK_MONTHS = 1
    const val MAX_LOOKBACK_MONTHS = 12
    const val SEED_BARS = 6
    const val CONTEXT_MAX_BARS = 5_000
    const val MAX_CONTEXT_M1 = 400_000
    /**
     * One Play tick per second. At 80 ms a "1×" replay revealed twelve candles a
     * second and the panel was rebuilt between the press and the release of a
     * tap, so Pause often never fired. Speed shortens this interval, never the number of bars in a step.
     */
    const val STEP_MS = 1_000L

    /** Every main-chart timeframe that M1 history can honestly reproduce. */
    val SUPPORTED_MINUTES: Set<Int> = setOf(1, 2, 3, 5, 10, 15, 30, 45, 60, 120, 180, 240, 300, MAX_MINUTES)
    val SPEEDS: List<Int> = listOf(1, 2, 5, 10, 20, 60, 120)

    fun normalize(minutes: Int): Int = if (minutes in SUPPORTED_MINUTES) minutes else 1

    fun duration(minutes: Int): Long = normalize(minutes) * MINUTE_MS

    fun bucketStart(time: Long, minutes: Int): Long {
        val span = duration(minutes)
        return Math.floorDiv(time - OFFSET_MS, span) * span + OFFSET_MS
    }

    fun bucketEnd(time: Long, minutes: Int): Long = bucketStart(time, minutes) + duration(minutes)

    /** Second-resolution chips resolve to M1: the archive has no finer bars. */
    fun minutesForInterval(value: String?): Int {
        val timeframe = ChartTimeframe.of(value) ?: return 1
        return when {
            timeframe.barMs == 0L -> MAX_MINUTES
            timeframe.barMs < MINUTE_MS -> 1
            else -> (timeframe.barMs / MINUTE_MS).toInt().coerceIn(1, MAX_MINUTES)
        }
    }

    /**
     * The chart timeframe whose nominal bar length is [minutes] — `1D` for a
     * full day, the matching intraday bar otherwise. Unlike [intervalForMinutes]
     * (which serves the replay's legacy rail value), this returns real
     * [ChartTimeframe] wire values the rest of the app parses.
     */
    fun timeframeForMinutes(minutes: Int): ChartTimeframe =
        ChartTimeframe.entries.firstOrNull { it.barMs == normalize(minutes).toLong() * MINUTE_MS }
            ?: ChartTimeframe.D1

    /**
     * The wire value the phone's top rail and the dashboard dropdown expect — always a
     * real [ChartTimeframe.value], never a label. Ten minutes is `10M` on the rail; the
     * old `10` matched no chip, so a 10M replay highlighted nothing and read "10".
     */
    fun intervalForMinutes(minutes: Int): String = when (normalize(minutes)) {
        2 -> "2"
        3 -> "3"
        5 -> "5"
        10 -> "10M"
        15 -> "15"
        30 -> "30"
        45 -> "45M"
        60 -> "1H"
        120 -> "2H"
        180 -> "3H"
        240 -> "4H"
        300 -> "5H"
        MAX_MINUTES -> "1D"
        else -> "1"
    }

    fun labelForMinutes(minutes: Int): String = ChartTimeframe.label(intervalForMinutes(minutes))

    /** Calendar months in the archive's fixed UTC−5 clock, not a 30-day guess. */
    fun lookbackStart(start: Long, months: Int): Long {
        val count = months.coerceIn(1, MAX_LOOKBACK_MONTHS).toLong()
        val zone = ZoneOffset.ofHours(-5)
        return Instant.ofEpochMilli(start).atOffset(zone).toLocalDate()
            .minusMonths(count).atStartOfDay().toInstant(zone).toEpochMilli()
    }

    /** One 24h step, in the archive's fixed UTC−5 arithmetic. */
    const val DAY_MS = 86_400_000L
    private val reservedDayZone = ZoneOffset.ofHours(-5)

    /**
     * The newest UTC−5 calendar day in the store — the *reserved day*. It stays
     * on the live chart, and the replay never reveals a bar inside it.
     */
    fun reservedDayStart(lastBar: Long): Long =
        Instant.ofEpochMilli(lastBar).atOffset(reservedDayZone).toLocalDate()
            .atStartOfDay().toInstant(reservedDayZone).toEpochMilli()

    /** The newest date a replay may start on: the day before the reserved day, UTC−5. */
    fun maxStartMillis(lastBar: Long): Long = reservedDayStart(lastBar) - DAY_MS

    /**
     * The reservation: bars at or after the start of the reserved day are out of
     * the replay's reach entirely, however long the session plays.
     */
    fun sessionCeiling(lastBar: Long): Long = reservedDayStart(lastBar)

    /** True when the store covers [months] of history before [start]. */
    fun hasPriorCoverage(oldest: Long, start: Long, months: Int): Boolean =
        oldest <= lookbackStart(start, months)

    /** The earliest start (UTC−5 local midnight) that still has [months] of prior data. */
    fun earliestStartWithLookback(oldest: Long, months: Int): Long {
        val count = months.coerceIn(1, MAX_LOOKBACK_MONTHS).toLong()
        var day = Instant.ofEpochMilli(oldest).atOffset(reservedDayZone).toLocalDate().plusMonths(count)
        // Calendar-month addition is not the inverse of subtraction at month
        // ends. Also, an archive may start after midnight. Move forward until
        // the lookback really reaches a stored bar, just like hasPriorCoverage.
        while (day.minusMonths(count).atStartOfDay().toInstant(reservedDayZone).toEpochMilli() < oldest) {
            day = day.plusDays(1)
        }
        return day.atStartOfDay().toInstant(reservedDayZone).toEpochMilli()
    }
}
