package de.eh.kalo.data

import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.temporal.ChronoUnit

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
    /** Weg 1: ID der angetippten Wiederholung ("<serie>_<zeitpunkt>"), [id] ist dann die Serie. */
    val instanceId: String? = null,
    /** Ursprünglicher Beginn der Wiederholung (ms), falls sie schon einzeln verschoben wurde. */
    val originalInstanceStart: Long? = null,
    /** Weg 2: einzeln geänderte Wiederholung einer Serie (eigene Zeile mit ORIGINAL_ID). */
    val isException: Boolean = false,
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
    /** Termin gehört zu einer Serie – [id] ist dann die ID der ganzen Serie. */
    val recurring: Boolean = false,
    /** Beginn/Ende der angetippten Wiederholung (ms), so wie sie angezeigt wurde. */
    val instanceBegin: Long? = null,
    val instanceEnd: Long? = null,
    val webLink: String? = null,
    /** Weg 1: ID der angetippten Wiederholung bei Google. */
    val instanceId: String? = null,
    /** Ursprünglicher Beginn der Wiederholung laut Serie (ms); sonst gilt [instanceBegin]. */
    val originalInstanceStart: Long? = null,
    /** Weg 2: einzeln geänderte Wiederholung, die als eigener Termin gespeichert ist. */
    val isException: Boolean = false,
    /** Ganztägig, wie beim Öffnen gespeichert (um eine Umstellung zu erkennen). */
    val originalAllDay: Boolean = allDay,
) {
    /** Beginn der Wiederholung im Serienmuster – Bezugspunkt für Ausnahmen und Teilung. */
    val seriesInstanceStart: Long? get() = originalInstanceStart ?: instanceBegin

    /** Beginn in ms. Ganztägig: UTC-Mitternacht. */
    fun startMillis(zone: ZoneId = ZoneId.systemDefault()): Long =
        if (allDay) startDate.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
        else LocalDateTime.of(startDate, startTime).atZone(zone).toInstant().toEpochMilli()

    /** Ende in ms. Ganztägig: UTC-Mitternacht nach dem letzten Tag (exklusiv). */
    fun endMillis(zone: ZoneId = ZoneId.systemDefault()): Long =
        if (allDay) endDate.plusDays(1).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
        else LocalDateTime.of(endDate, endTime).atZone(zone).toInstant().toEpochMilli()

    /** true, wenn Beginn, Ende oder "ganztägig" gegenüber der geöffneten Wiederholung geändert wurden. */
    fun timesChanged(zone: ZoneId = ZoneId.systemDefault()): Boolean =
        allDay != originalAllDay || startMillis(zone) != instanceBegin || endMillis(zone) != instanceEnd

    /**
     * Neuer Serienbeginn (ms) bei "alle Termine ändern": Die Serie verschiebt sich um dieselbe
     * Spanne wie die bearbeitete Wiederholung, ganztägig nur um ganze Tage.
     */
    fun shiftedSeriesStart(seriesStart: Long, zone: ZoneId = ZoneId.systemDefault()): Long {
        val oldZone = if (originalAllDay) ZoneOffset.UTC else zone
        val series = LocalDateTime.ofInstant(Instant.ofEpochMilli(seriesStart), oldZone)
        val old = LocalDateTime.ofInstant(Instant.ofEpochMilli(instanceBegin ?: seriesStart), oldZone)
        return if (allDay) {
            val days = ChronoUnit.DAYS.between(old.toLocalDate(), startDate)
            series.toLocalDate().plusDays(days).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
        } else {
            Recurrence.shiftedStart(series, old, LocalDateTime.of(startDate, startTime))
                .atZone(zone).toInstant().toEpochMilli()
        }
    }
}
