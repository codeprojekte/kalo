package de.eh.kalo.data

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.time.temporal.TemporalAdjusters
import java.time.temporal.WeekFields
import java.util.Locale

val GERMAN: Locale = Locale.GERMANY

/** Kalenderwoche nach ISO 8601 (wie in Deutschland üblich: Woche mit dem ersten Donnerstag ist KW 1). */
fun LocalDate.isoWeek(): Int = get(WeekFields.ISO.weekOfWeekBasedYear())

/** Wochen (Mo–So) eines Monats, inkl. der angrenzenden Tage der Nachbarmonate. 4 bis 6 Wochen. */
fun YearMonth.weeks(): List<List<LocalDate>> {
    val first = atDay(1).with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
    val last = atEndOfMonth()
    val weeks = mutableListOf<List<LocalDate>>()
    var start = first
    while (!start.isAfter(last)) {
        weeks += (0L..6L).map { start.plusDays(it) }
        start = start.plusWeeks(1)
    }
    return weeks
}

private val monthTitle = DateTimeFormatter.ofPattern("LLLL yyyy", GERMAN)
fun YearMonth.title(): String = format(monthTitle).replaceFirstChar { it.uppercase() }

/** Kurzform fürs Widget: die ersten drei Buchstaben des Monats und das Jahr, z. B. „Mär 2027“. */
fun YearMonth.shortTitle(): String = title().take(3) + " " + year
