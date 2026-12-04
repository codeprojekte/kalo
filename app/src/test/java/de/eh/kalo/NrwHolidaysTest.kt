package de.eh.kalo

import de.eh.kalo.data.isoWeek
import de.eh.kalo.data.weeks
import de.eh.kalo.holidays.NrwHolidays
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate
import java.time.YearMonth

class NrwHolidaysTest {
    @Test fun ostersonntag() {
        assertEquals(LocalDate.of(2024, 3, 31), NrwHolidays.easterSunday(2024))
        assertEquals(LocalDate.of(2025, 4, 20), NrwHolidays.easterSunday(2025))
        assertEquals(LocalDate.of(2026, 4, 5), NrwHolidays.easterSunday(2026))
        assertEquals(LocalDate.of(2027, 3, 28), NrwHolidays.easterSunday(2027))
        assertEquals(LocalDate.of(2038, 4, 25), NrwHolidays.easterSunday(2038))
    }

    @Test fun feiertage2026() {
        val h = NrwHolidays.forYear(2026)
        assertEquals(11, h.size)
        assertEquals("Karfreitag", h[LocalDate.of(2026, 4, 3)])
        assertEquals("Ostermontag", h[LocalDate.of(2026, 4, 6)])
        assertEquals("Christi Himmelfahrt", h[LocalDate.of(2026, 5, 14)])
        assertEquals("Pfingstmontag", h[LocalDate.of(2026, 5, 25)])
        assertEquals("Fronleichnam", h[LocalDate.of(2026, 6, 4)])
        assertEquals("Allerheiligen", h[LocalDate.of(2026, 11, 1)])
        assertNull(h[LocalDate.of(2026, 10, 31)]) // Reformationstag ist in NRW kein Feiertag
    }

    @Test fun kalenderwochen() {
        assertEquals(53, LocalDate.of(2026, 12, 31).isoWeek())
        assertEquals(53, LocalDate.of(2027, 1, 1).isoWeek())
        assertEquals(1, LocalDate.of(2027, 1, 4).isoWeek())
        assertEquals(49, LocalDate.of(2026, 12, 4).isoWeek())
        assertEquals(5, YearMonth.of(2026, 12).weeks().size)
        assertEquals(LocalDate.of(2026, 11, 30), YearMonth.of(2026, 12).weeks().first().first())
    }
}
