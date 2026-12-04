package de.eh.kalo.data

import android.provider.CalendarContract.Events
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId

/** Was die App für Serien in den Android-Kalenderspeicher schreibt (Weg 2). */
class EventValuesTest {
    private val berlin = ZoneId.of("Europe/Berlin")
    private fun ms(d: LocalDate, h: Int, m: Int = 0) = LocalDateTime.of(d, LocalTime.of(h, m)).atZone(berlin).toInstant().toEpochMilli()

    private val day = LocalDate.of(2027, 3, 2)
    private val series = EventValues.SeriesRow(
        id = 42, calendarId = 7, syncId = "abc123", title = "Chor", timeZone = "Europe/Berlin", allDay = false,
        dtStart = ms(LocalDate.of(2027, 1, 5), 9), rrule = "FREQ=WEEKLY;BYDAY=TU", duration = 3_600_000,
    )
    private val form = EventForm(
        id = "42", calendarId = "7", title = " Chor ", allDay = false, recurring = true,
        startDate = day, startTime = LocalTime.of(10, 30), endDate = day, endTime = LocalTime.of(12, 0),
        instanceBegin = ms(day, 9), instanceEnd = ms(day, 10),
    )

    @Test fun ausnahmeVerweistAufSerieUndHatEnde() {
        val v = EventValues.exception(form, series, ms(day, 9), berlin)
        assertEquals("Chor", v[Events.TITLE])
        assertEquals(ms(day, 10, 30), v[Events.DTSTART])
        // Eigene Zeile, kein Serien-Eintrag: festes Ende, keine Regel, keine DURATION.
        assertEquals(ms(day, 12), v[Events.DTEND])
        assertFalse(v.containsKey(Events.RRULE))
        assertFalse(v.containsKey(Events.DURATION))
        assertEquals(42L, v[Events.ORIGINAL_ID])
        assertEquals("abc123", v[Events.ORIGINAL_SYNC_ID])
        assertEquals(ms(day, 9), v[Events.ORIGINAL_INSTANCE_TIME])
        assertEquals(0, v[Events.ORIGINAL_ALL_DAY])
        assertEquals(7L, v[Events.CALENDAR_ID])
    }

    @Test fun ausnahmeOhneSyncIdNurMitOriginalId() {
        val v = EventValues.exception(form, series.copy(syncId = null), ms(day, 9), berlin)
        assertFalse(v.containsKey(Events.ORIGINAL_SYNC_ID))
        assertEquals(42L, v[Events.ORIGINAL_ID])
    }

    @Test fun absageHatZeitenDerWiederholung() {
        val v = EventValues.cancellation(series, ms(day, 9))
        assertEquals(Events.STATUS_CANCELED, v[Events.STATUS])
        assertEquals(ms(day, 9), v[Events.DTSTART])
        assertEquals(ms(day, 10), v[Events.DTEND])
        assertEquals(ms(day, 9), v[Events.ORIGINAL_INSTANCE_TIME])
        assertEquals("abc123", v[Events.ORIGINAL_SYNC_ID])
        assertEquals("Chor", v[Events.TITLE])
        assertEquals("Europe/Berlin", v[Events.EVENT_TIMEZONE])
    }

    @Test fun serienzeitenMitRegelUndDauer() {
        val v = EventValues.seriesTimes(form, series.dtStart, series.rrule, berlin)
        // Ohne RRULE zeigte Android nach dem Ändern nur noch einen Termin "11:00 – 11:00".
        assertEquals("FREQ=WEEKLY;BYDAY=TU", v[Events.RRULE])
        assertEquals("P5400S", v[Events.DURATION])
        assertTrue(v.containsKey(Events.DTEND))
        assertNull(v[Events.DTEND])
        assertEquals(series.dtStart, v[Events.DTSTART])
        assertEquals("Europe/Berlin", v[Events.EVENT_TIMEZONE])
    }

    @Test fun ganztaegigeSerieInUtc() {
        val f = form.copy(allDay = true, endDate = day.plusDays(1))
        val v = EventValues.seriesTimes(f, f.startMillis(berlin), "FREQ=YEARLY", berlin)
        assertEquals(1, v[Events.ALL_DAY])
        assertEquals("UTC", v[Events.EVENT_TIMEZONE])
        assertEquals("P2D", v[Events.DURATION])
    }
}
