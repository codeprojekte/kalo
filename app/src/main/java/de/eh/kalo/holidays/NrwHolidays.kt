package de.eh.kalo.holidays

import java.time.LocalDate
import java.time.Month
import java.util.concurrent.ConcurrentHashMap

/** Gesetzliche Feiertage in Nordrhein-Westfalen, lokal berechnet (keine Internetverbindung nötig). */
object NrwHolidays {
    private val cache = ConcurrentHashMap<Int, Map<LocalDate, String>>()

    fun forYear(year: Int): Map<LocalDate, String> = cache.getOrPut(year) {
        val easter = easterSunday(year)
        linkedMapOf(
            LocalDate.of(year, Month.JANUARY, 1) to "Neujahr",
            easter.minusDays(2) to "Karfreitag",
            easter.plusDays(1) to "Ostermontag",
            LocalDate.of(year, Month.MAY, 1) to "Tag der Arbeit",
            easter.plusDays(39) to "Christi Himmelfahrt",
            easter.plusDays(50) to "Pfingstmontag",
            easter.plusDays(60) to "Fronleichnam",
            LocalDate.of(year, Month.OCTOBER, 3) to "Tag der Deutschen Einheit",
            LocalDate.of(year, Month.NOVEMBER, 1) to "Allerheiligen",
            LocalDate.of(year, Month.DECEMBER, 25) to "1. Weihnachtstag",
            LocalDate.of(year, Month.DECEMBER, 26) to "2. Weihnachtstag",
        )
    }

    fun nameOf(date: LocalDate): String? = forYear(date.year)[date]

    fun isHoliday(date: LocalDate): Boolean = nameOf(date) != null

    /** Ostersonntag nach der Gaußschen Osterformel (anonymer gregorianischer Algorithmus). */
    fun easterSunday(year: Int): LocalDate {
        val a = year % 19
        val b = year / 100
        val c = year % 100
        val d = b / 4
        val e = b % 4
        val f = (b + 8) / 25
        val g = (b - f + 1) / 3
        val h = (19 * a + b - d - g + 15) % 30
        val i = c / 4
        val k = c % 4
        val l = (32 + 2 * e + 2 * i - h - k) % 7
        val m = (a + 11 * h + 22 * l) / 451
        val month = (h + l - 7 * m + 114) / 31
        val day = ((h + l - 7 * m + 114) % 31) + 1
        return LocalDate.of(year, month, day)
    }
}
