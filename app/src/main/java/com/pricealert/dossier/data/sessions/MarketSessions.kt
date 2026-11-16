package com.pricealert.dossier.data.sessions

import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * The four foreign-exchange trading floors, as hours rather than as prices.
 *
 * Each floor opens and closes on its own city's clock, so the window a user in
 * Tehran sees moves by an hour whenever that city changes to or from daylight
 * saving. Nothing here is hard-coded to a fixed UTC offset: the local open/close
 * hours are converted for the requested instant and zone, which is why the same
 * answer survives a DST change without a table of dates.
 *
 * The web dashboard renders exactly the object this module returns, so the phone
 * and the browser can never disagree about whether London is still open.
 */
data class MarketSession(
    val id: String,
    val city: String,
    /** Palette slot the surface paints the range with: muted | red | up | bone. */
    val tone: String,
    val zoneId: String,
    val openHour: Int,
    val closeHour: Int,
)

/** One contiguous piece of a session inside the displayed day. */
data class SessionSegment(val startMinute: Int, val endMinute: Int)

/** What a row on the sessions screen shows. */
data class SessionRow(
    val id: String,
    val city: String,
    val tone: String,
    /** Open right now, wherever the window started. */
    val openNow: Boolean,
    /** The displayed day's own window, in minutes from the day's midnight. */
    val startMinute: Int,
    val endMinute: Int,
    /** The same window split at midnight, plus any tail carried over from yesterday. */
    val segments: List<SessionSegment>,
    /** "00:30" / "09:30" in the displayed zone. */
    val opensAt: String,
    val closesAt: String,
    /** "Opens in 5h 11m" / "Closes in 1h 11m". */
    val hint: String,
    val minutesToChange: Long,
)

/** The London/New York hand-over, the busiest window of the day. */
data class OverlapView(
    val label: String,
    val active: Boolean,
    /** Palette slot of the floor the label names: up for the peak, the floor's own tone otherwise. */
    val tone: String,
    val startMinute: Int,
    val endMinute: Int,
    val segments: List<SessionSegment>,
    val times: String,
    val note: String,
    val minutesLeft: Long,
)

/** Everything the sessions surface needs, already computed on the phone. */
data class SessionsView(
    val zoneLabel: String,
    val utcOffset: String,
    val clock: String,
    val dateLabel: String,
    val rows: List<SessionRow>,
    val overlap: OverlapView,
    val note: String,
)

object MarketSessions {

    /** Hours are local to each city; the conversion happens at read time. */
    val ALL: List<MarketSession> = listOf(
        MarketSession("syd", "Sydney", "muted", "Australia/Sydney", 8, 17),
        MarketSession("tyo", "Tokyo", "red", "Asia/Tokyo", 9, 18),
        MarketSession("ldn", "London", "up", "Europe/London", 8, 17),
        MarketSession("nyc", "New York", "bone", "America/New_York", 8, 17),
    )

    /** London and New York share this many hours, which is where the volume is. */
    private const val OVERLAP_FIRST = "ldn"
    private const val OVERLAP_SECOND = "nyc"

    fun view(now: Instant = Instant.now(), zone: ZoneId = ZoneId.systemDefault()): SessionsView {
        val zoned = now.atZone(zone)
        val dayStart = zoned.toLocalDate().atStartOfDay(zone)
        val dayEnd = dayStart.plusDays(1)
        val dayStartInstant = dayStart.toInstant()
        val dayEndInstant = dayEnd.toInstant()

        val rows = ALL.map { session ->
            row(session, now, zone, zoned.toLocalDate(), dayStartInstant, dayEndInstant)
        }
        val openNow = rows.filter { it.openNow }.map { it.city }

        return SessionsView(
            zoneLabel = zoneLabel(zone),
            utcOffset = utcOffset(now, zone),
            clock = zoned.format(DateTimeFormatter.ofPattern("HH:mm", Locale.US)),
            dateLabel = zoned.format(DateTimeFormatter.ofPattern("EEEE, d MMMM", Locale.US)),
            rows = rows,
            overlap = overlap(rows, openNow, dayStart, now),
            note = "Hours move by 1h when daylight saving changes in each city.",
        )
    }

    /**
     * The floor open at [moment], in market order — Sydney, Tokyo, London, New
     * York — or null in the dead hours between New York's close and Sydney's open.
     *
     * A journal trade stores its date, not the hour it was taken, so the analysis
     * attributes it by the time the record was written and labels the panel that
     * way. When two floors overlap the earlier one wins, so a trade is counted
     * once rather than twice.
     */
    /**
     * The journal's session line for [moment]: the open floors in market order,
     * or "Closed" between New York's close and Sydney's open.
     *
     * The journal stores this as text, so it must be a finished sentence and not
     * an id a later reader has to resolve.
     */
    fun labelAt(moment: Instant, zone: ZoneId = ZoneId.systemDefault()): String {
        val today = moment.atZone(zone).toLocalDate()
        val open = ALL.filter { overlaps(it, moment, today) }.map { it.city }
        return open.joinToString(" + ").ifBlank { "Closed" }
    }

    fun openAt(moment: Instant, zone: ZoneId = ZoneId.systemDefault()): String? {
        val today = moment.atZone(zone).toLocalDate()
        return ALL.firstOrNull { session -> overlaps(session, moment, today) }?.city
    }

    private fun overlaps(session: MarketSession, moment: Instant, today: LocalDate): Boolean {
        val city = ZoneId.of(session.zoneId)
        return (-1..1).any { shift ->
            val (open, close) = window(session, today.plusDays(shift.toLong()), city)
            !moment.isBefore(open) && moment.isBefore(close)
        }
    }

    /**
     * One open/close pair, anchored on the city-local date the session opens.
     *
     * A floor that closes after midnight — New York is 16:30 to 01:30 in Tehran — has a
     * close clock *earlier* than its open clock, so its close belongs to the next day.
     * Comparing the two on the same date made such a floor look shut all evening while
     * the overlap band behind it was lit: the badge said PEAK OVERLAP and the card said
     * CLOSED at the same instant.
     */
    private fun window(
        session: MarketSession,
        openDate: LocalDate,
        city: ZoneId,
    ): Pair<Instant, Instant> {
        val open = ZonedDateTime.of(openDate, LocalTime.of(session.openHour, 0), city).toInstant()
        val closeDate = if (session.closeHour <= session.openHour) openDate.plusDays(1) else openDate
        val close = ZonedDateTime.of(closeDate, LocalTime.of(session.closeHour, 0), city).toInstant()
        return open to close
    }

    // ---------------------------------------------------------------- one floor

    private fun row(
        session: MarketSession,
        now: Instant,
        zone: ZoneId,
        displayDate: LocalDate,
        dayStart: Instant,
        dayEnd: Instant,
    ): SessionRow {
        val cityZone = runCatching { ZoneId.of(session.zoneId) }.getOrDefault(zone)
        val windows = windowsAround(session, now, cityZone)
        val current = windows.firstOrNull { !now.isBefore(it.first) && now.isBefore(it.second) }
        val nextOpen = windows.filter { it.first.isAfter(now) }.minByOrNull { it.first }
        val nextChange = current?.second ?: nextOpen?.first ?: now
        val minutes = Duration.between(now, nextChange).toMinutes().coerceAtLeast(0)

        // The row shows the window that opens on the displayed day; the bar and the
        // countdown therefore always describe the same session.
        val todayWindow = windows.firstOrNull { it.first.atZone(zone).toLocalDate() == displayDate }
            ?: windows.firstOrNull { it.second.isAfter(dayStart) && it.first.isBefore(dayEnd) }
            ?: windows[2]

        val startMinute = wallMinute(todayWindow.first.atZone(zone).toLocalDateTime(), displayDate).coerceIn(0, 2880)
        val endMinute = wallMinute(todayWindow.second.atZone(zone).toLocalDateTime(), displayDate).coerceIn(0, 2880)
        val segments = segmentsOf(windows, dayStart, dayEnd, zone, displayDate)

        return SessionRow(
            id = session.id,
            city = session.city,
            tone = session.tone,
            openNow = current != null,
            startMinute = startMinute,
            endMinute = endMinute,
            segments = segments,
            opensAt = clock(todayWindow.first, zone),
            closesAt = clock(todayWindow.second, zone),
            hint = if (current != null) "Closes in ${duration(minutes)}" else "Opens in ${duration(minutes)}",
            minutesToChange = minutes,
        )
    }

    /** Every open/close pair whose city-local date is within two days of now. */
    private fun windowsAround(
        session: MarketSession,
        now: Instant,
        cityZone: ZoneId,
    ): List<Pair<Instant, Instant>> {
        val today = now.atZone(cityZone).toLocalDate()
        return (-2L..2L).map { offset ->
            window(session, today.plusDays(offset), cityZone)
        }
    }

    /**
     * Project actual instants onto the displayed 00:00–24:00 wall-clock face.
     * Elapsed minutes since midnight are wrong after a DST jump: 09:00 would
     * appear at 08:00 in spring and 10:00 in autumn. Split at zone transitions
     * so a skipped hour stays empty and a repeated hour can be merged safely.
     */
    private fun segmentsOf(
        windows: List<Pair<Instant, Instant>>,
        dayStart: Instant,
        dayEnd: Instant,
        zone: ZoneId,
        date: LocalDate,
    ): List<SessionSegment> {
        val out = mutableListOf<SessionSegment>()
        windows.forEach { (open, close) ->
            var from = maxOf(open, dayStart)
            val to = minOf(close, dayEnd)
            while (from.isBefore(to)) {
                val transition = zone.rules.nextTransition(from)?.takeIf { !it.instant.isAfter(to) }
                val until = transition?.instant ?: to
                val start = wallMinute(from.atZone(zone).toLocalDateTime(), date).coerceIn(0, 1440)
                val endClock = transition?.dateTimeBefore ?: until.atZone(zone).toLocalDateTime()
                val end = wallMinute(endClock, date).coerceIn(0, 1440)
                if (end > start) out += SessionSegment(start, end)
                from = until
            }
        }
        return out.sortedBy { it.startMinute }.fold(mutableListOf<SessionSegment>()) { acc, segment ->
            val last = acc.lastOrNull()
            if (last != null && segment.startMinute <= last.endMinute) {
                acc[acc.lastIndex] = last.copy(endMinute = maxOf(last.endMinute, segment.endMinute))
            } else {
                acc += segment
            }
            acc
        }
    }

    // -------------------------------------------------------------- the overlap

    private fun overlap(
        rows: List<SessionRow>,
        openCities: List<String>,
        dayStart: ZonedDateTime,
        now: Instant,
    ): OverlapView {
        val first = ALL.first { it.id == OVERLAP_FIRST }
        val second = ALL.first { it.id == OVERLAP_SECOND }
        val a = rows.first { it.id == first.id }
        val b = rows.first { it.id == second.id }

        // Intersect actual instants before projecting to the wall clock. On the
        // autumn DST change two different instants can share the same clock time.
        val firstWindows = windowsAround(first, now, ZoneId.of(first.zoneId))
        val secondWindows = windowsAround(second, now, ZoneId.of(second.zoneId))
        val shared = firstWindows.flatMap { one -> secondWindows.mapNotNull { other ->
            val start = maxOf(one.first, other.first)
            val end = minOf(one.second, other.second)
            if (end.isAfter(start)) start to end else null
        } }
        val dayFrom = dayStart.toInstant()
        val dayTo = dayStart.plusDays(1).toInstant()
        val merged = segmentsOf(shared, dayFrom, dayTo, dayStart.zone, dayStart.toLocalDate())
        val active = openCities.contains(first.city) && openCities.contains(second.city)
        val clockMinute = wallMinute(now.atZone(dayStart.zone).toLocalDateTime(), dayStart.toLocalDate())
        val window = (if (active) merged.firstOrNull { clockMinute in it.startMinute until it.endMinute } else null)
            ?: merged.firstOrNull()
        val startMinute = window?.startMinute ?: 0
        val endMinute = window?.endMinute ?: 0
        // Countdown is elapsed real time to the first close, not wall-clock
        // arithmetic, which is ambiguous at DST and across midnight.
        val minutesLeft = if (active) minOf(a.minutesToChange, b.minutesToChange) else 0L
        val actualWindow = (if (active) shared.firstOrNull { !now.isBefore(it.first) && now.isBefore(it.second) } else null)
            ?: shared.firstOrNull { !it.first.isBefore(dayFrom) && it.first.isBefore(dayTo) }
            ?: shared.firstOrNull { it.second.isAfter(dayFrom) && it.first.isBefore(dayTo) }
        val times = actualWindow?.let { "${clock(it.first, dayStart.zone)} – ${clock(it.second, dayStart.zone)}" } ?: "—"
        val note = when {
            active -> "${first.city} and ${second.city} are both open. The overlap ends in ${duration(minutesLeft)}."
            window != null -> "The ${first.city}–${second.city} overlap runs $times, when volume is at its peak."
            else -> "No overlap in this 24-hour window."
        }
        val label = when {
            active -> "PEAK OVERLAP"
            openCities.isNotEmpty() -> "${openCities.first().uppercase(Locale.US)} SESSION"
            else -> "MARKET CLOSED"
        }
        // The pill names one floor at a time, so its dot wears that floor's colour
        // instead of a generic grey — the same tone the row and the bar use.
        val tone = when {
            active -> "up"
            openCities.isNotEmpty() -> ALL.firstOrNull { it.city == openCities.first() }?.tone ?: "muted"
            else -> "muted"
        }

        return OverlapView(
            label = label,
            active = active,
            tone = tone,
            startMinute = startMinute,
            endMinute = endMinute,
            segments = merged,
            times = times,
            note = note,
            minutesLeft = minutesLeft,
        )
    }

    // ------------------------------------------------------------------ helpers

    private fun wallMinute(time: LocalDateTime, date: LocalDate): Int =
        ((time.toLocalDate().toEpochDay() - date.toEpochDay()) * 1440L + time.hour * 60 + time.minute).toInt()

    private fun clock(at: Instant, zone: ZoneId): String =
        at.atZone(zone).format(DateTimeFormatter.ofPattern("HH:mm", Locale.US))

    /** "1h 11m" / "48m" — never "1h 0m". */
    fun duration(minutes: Long): String {
        val safe = minutes.coerceAtLeast(0)
        val hours = safe / 60
        val rest = safe % 60
        return when {
            hours > 0 && rest > 0 -> "${hours}h ${rest}m"
            hours > 0 -> "${hours}h"
            else -> "${rest}m"
        }
    }

    /** "Tehran · UTC+3:30", the line under the title. */
    fun zoneLabel(zone: ZoneId): String {
        val city = zone.id.substringAfterLast('/').replace('_', ' ')
        return if (city.isBlank()) zone.id else city
    }

    fun utcOffset(now: Instant, zone: ZoneId): String {
        val total = zone.rules.getOffset(now).totalSeconds / 60
        val sign = if (total < 0) "-" else "+"
        val hours = kotlin.math.abs(total) / 60
        val minutes = kotlin.math.abs(total) % 60
        return if (minutes == 0) "UTC$sign$hours" else "UTC$sign$hours:${String.format(Locale.US, "%02d", minutes)}"
    }
}
