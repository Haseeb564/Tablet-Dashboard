package io.github.haseeb564.dashboard

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId

class CalendarTest {
    private val now = LocalDateTime.of(2026, 12, 20, 11, 0)

    private fun event(title: String, start: String, end: String, allDay: Boolean = false) =
        CalendarEvent(title, LocalDateTime.parse(start), LocalDateTime.parse(end), allDay, 0)

    @Test
    fun showsCurrentAndNearestNext() {
        val picked = pickEvents(
            listOf(
                event("later", "2026-12-21T09:00", "2026-12-21T10:00"),
                event("over", "2026-12-20T09:00", "2026-12-20T10:00"),
                event("now", "2026-12-20T10:30", "2026-12-20T11:30"),
                event("next", "2026-12-20T15:00", "2026-12-20T16:00"),
            ),
            now,
        )
        assertEquals("now", picked.current?.title)
        assertEquals("next", picked.next?.title)
    }

    @Test
    fun switchesExactlyOnTheMinute() {
        val picked = pickEvents(
            listOf(
                event("ends now", "2026-12-20T10:00", "2026-12-20T11:00"),
                event("starts now", "2026-12-20T11:00", "2026-12-20T12:00"),
            ),
            now,
        )
        assertEquals("starts now", picked.current?.title)
        assertNull(picked.next)
    }

    @Test
    fun timedEventBeatsAllDayOneUntilItEnds() {
        val events = listOf(
            event("meeting", "2026-12-20T10:00", "2026-12-20T11:30"),
            event("holiday", "2026-12-20T00:00", "2026-12-21T00:00", allDay = true),
        )
        assertEquals("meeting", pickEvents(events, now).current?.title)
        assertEquals("holiday", pickEvents(events, now.plusHours(1)).current?.title)
    }

    @Test
    fun overlappingEventsShowTheLatestStarted() {
        val picked = pickEvents(
            listOf(
                event("conference", "2026-12-20T08:00", "2026-12-20T18:00"),
                event("talk", "2026-12-20T10:45", "2026-12-20T11:15"),
            ),
            now,
        )
        assertEquals("talk", picked.current?.title)
    }

    @Test
    fun nothingPlanned() {
        assertEquals(CalendarState.Ready(null, null), pickEvents(emptyList(), now))
    }

    @Test
    fun allDayEventsKeepTheirDateInEveryTimeZone() {
        val begin = Instant.parse("2026-12-20T00:00:00Z").toEpochMilli()
        val end = Instant.parse("2026-12-21T00:00:00Z").toEpochMilli()
        for (zone in listOf("America/Los_Angeles", "UTC", "Asia/Riyadh", "Pacific/Auckland")) {
            val event = calendarEvent("holiday", begin, end, allDay = true, color = 0, zone = ZoneId.of(zone))
            assertEquals(zone, LocalDateTime.of(2026, 12, 20, 0, 0), event.start)
            assertEquals(zone, LocalDateTime.of(2026, 12, 21, 0, 0), event.end)
        }
    }

    @Test
    fun timedEventsUseTheTabletsTimeZone() {
        val begin = Instant.parse("2026-12-20T06:00:00Z").toEpochMilli()
        val event = calendarEvent(" ", begin, begin + 3_600_000, allDay = false, color = 0, zone = ZoneId.of("Asia/Riyadh"))
        assertEquals(LocalDateTime.of(2026, 12, 20, 9, 0), event.start)
        assertEquals("Untitled event", event.title)
    }
}
