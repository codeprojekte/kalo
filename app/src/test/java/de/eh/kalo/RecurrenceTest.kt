package de.eh.kalo

import de.eh.kalo.data.EventForm
import de.eh.kalo.data.Recurrence
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZoneOffset

class RecurrenceTest {
    private val berlin = ZoneId.of("Europe/Berlin")

    private fun utcMidnight(d: LocalDate) = d.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
    private fun berlinMs(d: LocalDate, h: Int, m: Int = 0) = LocalDateTime.of(d, LocalTime.of(h, m)).atZone(berlin).toInstant().toEpochMilli()

    @Test
    fun endBeforeTimedSetsUtcUntilAndDropsCount() {
        // 10. März 2026, 9:00 Berlin = 8:00 UTC → UNTIL eine Sekunde davor
        val r = Recurrence.endBefore("FREQ=WEEKLY;BYDAY=TU;COUNT=10", berlinMs(LocalDate.of(2026, 3, 10), 9), allDay = false)
        assertEquals("FREQ=WEEKLY;BYDAY=TU;UNTIL=20260310T075959Z", r)
    }

    @Test
    fun endBeforeAllDayUsesPreviousDate() {
        val r = Recurrence.endBefore("RRULE:FREQ=YEARLY;UNTIL=20300101", utcMidnight(LocalDate.of(2027, 5, 1)), allDay = true)
        assertEquals("RRULE:FREQ=YEARLY;UNTIL=20270430", r)
    }

    @Test
    fun countIsReadAndReplaced() {
        assertEquals(10, Recurrence.count("RRULE:FREQ=DAILY;COUNT=10"))
        assertNull(Recurrence.count("FREQ=DAILY"))
        assertEquals("RRULE:FREQ=DAILY;COUNT=7", Recurrence.withCount("RRULE:FREQ=DAILY;COUNT=10", 7))
        assertEquals("FREQ=DAILY;COUNT=1", Recurrence.withCount("FREQ=DAILY;COUNT=3", -2))
    }

    @Test
    fun ruleLinesAreRecognised() {
        assertTrue(Recurrence.isRule("RRULE:FREQ=DAILY"))
        assertTrue(Recurrence.isRule("FREQ=DAILY"))
        assertFalse(Recurrence.isRule("EXDATE;VALUE=DATE:20270101"))
    }

    @Test
    fun adaptUntilSwitchesBetweenDateAndTime() {
        assertEquals("FREQ=DAILY;UNTIL=20270115", Recurrence.adaptUntil("FREQ=DAILY;UNTIL=20270115T120000Z", true, berlin))
        // 15. Januar 23:59:59 Berlin = 22:59:59 UTC
        assertEquals("FREQ=DAILY;UNTIL=20270115T225959Z", Recurrence.adaptUntil("FREQ=DAILY;UNTIL=20270115", false, berlin))
        assertEquals("FREQ=DAILY", Recurrence.adaptUntil("FREQ=DAILY", false, berlin))
        assertEquals("FREQ=DAILY;UNTIL=20270115", Recurrence.adaptUntil("FREQ=DAILY;UNTIL=20270115", true, berlin))
    }

    @Test
    fun androidDurationRoundTrip() {
        assertEquals("P3600S", Recurrence.androidDuration(false, 3_600_000))
        assertEquals("P2D", Recurrence.androidDuration(true, 2 * 86_400_000L))
        assertEquals(3_600_000L, Recurrence.parseAndroidDuration("P3600S"))
        assertEquals(5_400_000L, Recurrence.parseAndroidDuration("PT1H30M"))
        assertEquals(86_400_000L, Recurrence.parseAndroidDuration("P1D"))
        assertEquals(7 * 86_400_000L, Recurrence.parseAndroidDuration("P1W"))
        assertNull(Recurrence.parseAndroidDuration("P"))
        assertNull(Recurrence.parseAndroidDuration(null))
    }

    private fun timedForm(day: LocalDate, from: LocalTime, to: LocalTime) = EventForm(
        id = "1", calendarId = "c", allDay = false,
        startDate = day, startTime = from, endDate = day, endTime = to, recurring = true,
    )

    @Test
    fun unchangedFormKeepsSeriesTimes() {
        val day = LocalDate.of(2027, 3, 2)
        val f = timedForm(day, LocalTime.of(9, 0), LocalTime.of(10, 0)).let {
            it.copy(instanceBegin = it.startMillis(berlin), instanceEnd = it.endMillis(berlin))
        }
        assertFalse(f.timesChanged(berlin))
        assertTrue(f.copy(endTime = LocalTime.of(11, 0)).timesChanged(berlin))
        assertTrue(f.copy(allDay = true).timesChanged(berlin))
    }

    @Test
    fun shiftedSeriesStartMovesByTheSameAmount() {
        // Serie seit 5. Januar (Winterzeit) um 9:00; die Wiederholung am 2. März wird auf 10:30 gelegt.
        val seriesStart = berlinMs(LocalDate.of(2027, 1, 5), 9)
        val day = LocalDate.of(2027, 3, 2)
        val f = timedForm(day, LocalTime.of(10, 30), LocalTime.of(11, 30))
            .copy(instanceBegin = berlinMs(day, 9), instanceEnd = berlinMs(day, 10))
        assertEquals(berlinMs(LocalDate.of(2027, 1, 5), 10, 30), f.shiftedSeriesStart(seriesStart, berlin))
    }

    @Test
    fun shiftedSeriesStartAcrossSummerTimeKeepsWallClock() {
        // Serie im Winter, bearbeitete Wiederholung im Sommer: Uhrzeit bleibt 9:00, nur der Tag wandert.
        val seriesStart = berlinMs(LocalDate.of(2027, 1, 5), 9)
        val day = LocalDate.of(2027, 7, 6)
        val f = timedForm(day.plusDays(1), LocalTime.of(9, 0), LocalTime.of(10, 0))
            .copy(instanceBegin = berlinMs(day, 9), instanceEnd = berlinMs(day, 10))
        assertEquals(berlinMs(LocalDate.of(2027, 1, 6), 9), f.shiftedSeriesStart(seriesStart, berlin))
    }

    @Test
    fun shiftedSeriesStartAllDayMovesWholeDays() {
        val seriesStart = utcMidnight(LocalDate.of(2027, 1, 1))
        val f = EventForm(
            id = "1", calendarId = "c", allDay = true, recurring = true,
            startDate = LocalDate.of(2027, 2, 3), startTime = LocalTime.of(9, 0),
            endDate = LocalDate.of(2027, 2, 3), endTime = LocalTime.of(10, 0),
            instanceBegin = utcMidnight(LocalDate.of(2027, 2, 1)),
        )
        assertEquals(utcMidnight(LocalDate.of(2027, 1, 3)), f.shiftedSeriesStart(seriesStart, berlin))
    }
}
