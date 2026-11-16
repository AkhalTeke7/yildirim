package com.pricealert.dossier.data.sessions

import java.time.Instant
import java.time.ZoneId

private fun session(view: SessionsView, id: String) = view.rows.first { it.id == id }
private fun expect(actual: Any?, expected: Any?, message: String) {
    check(actual == expected) { "$message: expected $expected, got $actual" }
}
private fun seg(start: Int, end: Int) = SessionSegment(start, end)

fun main() {
    val berlin = ZoneId.of("Europe/Berlin")
    val spring = MarketSessions.view(Instant.parse("2026-03-29T12:00:00Z"), berlin)
    expect(spring.clock, "14:00", "spring clock")
    expect(session(spring, "ldn").opensAt, "09:00", "London spring open")
    expect(session(spring, "ldn").segments, listOf(seg(540, 1080)), "London uses wall hours after spring jump")
    expect(session(spring, "tyo").segments, listOf(seg(60, 120), seg(180, 660)), "skipped Berlin hour is not drawn")
    expect(spring.overlap.times, "14:00 – 18:00", "spring overlap")
    expect(spring.overlap.minutesLeft, 240L, "spring overlap countdown")

    val autumn = MarketSessions.view(Instant.parse("2026-10-25T12:00:00Z"), berlin)
    expect(autumn.clock, "13:00", "autumn clock")
    expect(session(autumn, "ldn").segments, listOf(seg(540, 1080)), "London uses wall hours after autumn repeat")
    expect(session(autumn, "nyc").segments, listOf(seg(780, 1320)), "New York before US DST change")
    expect(session(autumn, "tyo").segments, listOf(seg(120, 600)), "repeated wall hour is merged")
    expect(autumn.overlap.times, "13:00 – 18:00", "autumn overlap")
    expect(autumn.overlap.minutesLeft, 300L, "autumn overlap countdown")

    val tokyo = MarketSessions.view(Instant.parse("2026-01-05T13:00:00Z"), ZoneId.of("Asia/Tokyo"))
    expect(tokyo.clock, "22:00", "cross-midnight clock")
    expect(tokyo.overlap.active, true, "cross-midnight overlap active")
    expect(tokyo.overlap.segments, listOf(seg(0, 120), seg(1320, 1440)), "cross-midnight overlap segments")
    expect(tokyo.overlap.times, "22:00 – 02:00", "full cross-midnight overlap is labelled")
    expect(tokyo.overlap.startMinute, 1320, "active piece selected instead of yesterday's tail")
    expect(tokyo.overlap.minutesLeft, 240L, "cross-midnight countdown uses the actual close")
    println("OK — session wall-clock segments, DST transitions and cross-midnight countdown")
}
