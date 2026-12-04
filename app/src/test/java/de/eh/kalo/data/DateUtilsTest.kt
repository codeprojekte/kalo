package de.eh.kalo.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth

class DateUtilsTest {
    @Test fun kwJahreswechsel() {
        // 2020 hatte 53 Wochen, 2021 begann mit KW 53 des Vorjahres
        assertEquals(53, LocalDate.of(2020, 12, 31).isoWeek())
        assertEquals(53, LocalDate.of(2021, 1, 3).isoWeek())
        assertEquals(1, LocalDate.of(2021, 1, 4).isoWeek())
        // 29.12.2025 (Montag) gehört schon zu KW 1/2026
        assertEquals(1, LocalDate.of(2025, 12, 29).isoWeek())
        assertEquals(52, LocalDate.of(2025, 12, 28).isoWeek())
    }

    @Test fun kwWochenbeginnMontag() {
        // Sonntag gehört noch zur alten Woche, Montag beginnt die neue
        assertEquals(49, LocalDate.of(2026, 12, 6).isoWeek())
        assertEquals(50, LocalDate.of(2026, 12, 7).isoWeek())
    }

    @Test fun wochenSindImmerMontagBisSonntag() {
        for (year in 2024..2030) for (month in 1..12) {
            val ym = YearMonth.of(year, month)
            val weeks = ym.weeks()
            assertTrue("$ym: ${weeks.size} Wochen", weeks.size in 4..6)
            for (w in weeks) {
                assertEquals(7, w.size)
                assertEquals(DayOfWeek.MONDAY, w.first().dayOfWeek)
                assertEquals(DayOfWeek.SUNDAY, w.last().dayOfWeek)
                // lückenlos
                w.zipWithNext().forEach { (a, b) -> assertEquals(a.plusDays(1), b) }
            }
            // erster und letzter Monatstag sind enthalten, keine überflüssige Woche
            assertTrue(weeks.first().contains(ym.atDay(1)))
            assertTrue(weeks.last().contains(ym.atEndOfMonth()))
        }
    }

    @Test fun februarMitVierWochen() {
        // Februar 2027 beginnt an einem Montag und hat 28 Tage → genau 4 Wochen
        val weeks = YearMonth.of(2027, 2).weeks()
        assertEquals(4, weeks.size)
        assertEquals(LocalDate.of(2027, 2, 1), weeks.first().first())
        assertEquals(LocalDate.of(2027, 2, 28), weeks.last().last())
    }

    @Test fun monatMitSechsWochen() {
        // August 2026: 1. ist ein Samstag, 31. ein Montag
        val weeks = YearMonth.of(2026, 8).weeks()
        assertEquals(6, weeks.size)
        assertEquals(LocalDate.of(2026, 7, 27), weeks.first().first())
        assertEquals(LocalDate.of(2026, 9, 6), weeks.last().last())
    }

    @Test fun monatstitelDeutsch() {
        assertEquals("März 2026", YearMonth.of(2026, 3).title())
        assertEquals("Dezember 2026", YearMonth.of(2026, 12).title())
    }
}
