package de.eh.kalo.data

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.util.TimeZone

class CalendarSourceTest {
    private lateinit var savedZone: TimeZone

    @Before fun setUp() {
        savedZone = TimeZone.getDefault()
        TimeZone.setDefault(TimeZone.getTimeZone("Europe/Berlin"))
    }

    @After fun tearDown() = TimeZone.setDefault(savedZone)

    private class FakeSource(private val events: List<EventInstance>) : CalendarSource {
        override val mode = SyncMode.DEVICE
        override fun isReady() = true
        override fun calendars() = emptyList<CalendarInfo>()
        override fun instances(from: LocalDate, to: LocalDate, hidden: Set<String>) =
            events.filter { it.calendarId !in hidden }
        override fun loadEvent(calendarId: String, eventId: String): EventDetails? = null
        override fun saveEvent(form: EventForm, scope: RecurrenceScope) = ""
        override fun deleteEvent(form: EventForm, scope: RecurrenceScope) = Unit
    }

    private fun allDay(id: String, first: LocalDate, days: Long = 1, cal: String = "c") = EventInstance(
        eventId = id, title = id, allDay = true, calendarId = cal, color = 0, location = null,
        begin = first.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli(),
        end = first.plusDays(days).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli(),
    )

    private fun timed(id: String, start: LocalDateTime, hours: Long = 1, cal: String = "c"): EventInstance {
        val b = start.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        return EventInstance(
            eventId = id, title = id, allDay = false, calendarId = cal, color = 0, location = null,
            begin = b, end = b + hours * 3_600_000,
        )
    }

    @Test fun ganztaegigeZuerstDannNachBeginn() {
        val day = LocalDate.of(2026, 12, 4)
        val src = FakeSource(listOf(
            timed("spaet", day.atTime(18, 0)),
            timed("frueh", day.atTime(8, 0)),
            allDay("feiertag", day),
        ))
        val map = src.eventsByDay(day, day, emptySet())
        assertEquals(listOf("feiertag", "frueh", "spaet"), map[day]!!.map { it.eventId })
    }

    @Test fun mehrtaegigeTermineWerdenAufTageVerteiltUndBeschnitten() {
        val from = LocalDate.of(2026, 12, 1)
        val to = LocalDate.of(2026, 12, 31)
        // Urlaub 29.11.–2.12.: im Dezember nur am 1. und 2. sichtbar
        val src = FakeSource(listOf(allDay("urlaub", LocalDate.of(2026, 11, 29), days = 4)))
        val map = src.eventsByDay(from, to, emptySet())
        assertEquals(setOf(LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 2)), map.keys)
    }

    @Test fun ausgeblendeteKalenderFehlen() {
        val day = LocalDate.of(2026, 12, 4)
        val src = FakeSource(listOf(allDay("a", day, cal = "sichtbar"), allDay("b", day, cal = "versteckt")))
        val map = src.eventsByDay(day, day, setOf("versteckt"))
        assertEquals(listOf("a"), map[day]!!.map { it.eventId })
    }

    @Test fun leererTag() {
        val day = LocalDate.of(2026, 12, 4)
        assertNull(FakeSource(emptyList()).eventsByDay(day, day, emptySet())[day])
    }
}
