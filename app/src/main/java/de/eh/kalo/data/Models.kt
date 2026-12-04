package de.eh.kalo.data

import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZoneOffset

/**
 * Ein Kalender. Die ID ist je nach Synchronisierungsart die Zeilennummer im Android-Kalenderspeicher
 * oder die Kalender-ID bei Google (z. B. "name@gmail.com") – deshalb als Text.
 */
data class CalendarInfo(
    val id: String,
    val name: String,
    val accountName: String,
    val accountType: String,
    val color: Int,
    val writable: Boolean,
    val isPrimary: Boolean,
    /** Standard-Erinnerung des Kalenders in Minuten (nur bei direkter Google-Anbindung bekannt). */
    val defaultReminder: Int? = null,
) {
    val isGoogle: Boolean get() = accountType == GOOGLE_ACCOUNT_TYPE

    companion object {
        const val GOOGLE_ACCOUNT_TYPE = "com.google"
    }
}

/** Ein einzelnes Vorkommen eines Termins (bei Serienterminen: eine Wiederholung). */
data class EventInstance(
    val eventId: String,
    val title: String,
    /** Beginn/Ende in ms. Ganztägige Termine: UTC-Mitternacht, Ende exklusiv. */
    val begin: Long,
    val end: Long,
    val allDay: Boolean,
    val calendarId: String,
    val color: Int,
    val location: String?,
    /** Link zum Termin im Google Kalender (Web), falls bekannt. */
    val webLink: String? = null,
) {
    /** Alle Kalendertage, die dieser Termin berührt. Ganztägige Termine liegen in UTC. */
    fun days(zone: ZoneId = ZoneId.systemDefault()): List<LocalDate> {
        val start: LocalDate
        val last: LocalDate
        if (allDay) {
            start = Instant.ofEpochMilli(begin).atZone(ZoneOffset.UTC).toLocalDate()
            val endExclusive = Instant.ofEpochMilli(end).atZone(ZoneOffset.UTC).toLocalDate()
            last = maxOf(start, endExclusive.minusDays(1))
        } else {
            start = Instant.ofEpochMilli(begin).atZone(zone).toLocalDate()
            last = maxOf(start, Instant.ofEpochMilli(maxOf(begin, end - 1)).atZone(zone).toLocalDate())
        }
        return generateSequence(start) { it.plusDays(1) }.takeWhile { !it.isAfter(last) }.take(400).toList()
    }
}

/** Ein Termin mit allen Angaben (bei Serien: die Serie bzw. die angetippte Wiederholung). */
data class EventDetails(
    val id: String,
    val calendarId: String,
    val title: String,
    val description: String,
    val location: String,
    val dtStart: Long,
    val dtEnd: Long?,
    val allDay: Boolean,
    /** true, wenn der Termin zu einer Serie gehört. */
    val recurring: Boolean,
    val reminderMinutes: Int?,
    val webLink: String? = null,
)

/** Formularzustand für "Neuer Termin" / "Termin bearbeiten". */
data class EventForm(
    val id: String? = null,
    val calendarId: String?,
    val title: String = "",
    val location: String = "",
    val description: String = "",
    val allDay: Boolean = false,
    val startDate: LocalDate,
    val startTime: LocalTime,
    val endDate: LocalDate,
    val endTime: LocalTime,
    val reminderMinutes: Int? = 30,
    /** Serientermine bearbeitet die App (noch) nicht selbst. */
    val recurring: Boolean = false,
    val instanceBegin: Long? = null,
    val instanceEnd: Long? = null,
    val webLink: String? = null,
)
