package de.eh.kalo.data

import android.provider.CalendarContract.Events
import java.time.ZoneId

/**
 * Baut die Spalten für den Android-Kalenderspeicher (Weg 2) als einfache Map – ohne Android-Klassen,
 * damit es sich in Unit-Tests prüfen lässt. [CalendarRepository] macht daraus ContentValues.
 * Ein Wert null bedeutet: Spalte leeren.
 */
object EventValues {
    /** Die Serie, wie sie im Kalenderspeicher steht. */
    data class SeriesRow(
        val id: Long,
        val calendarId: Long,
        /** ID bei Google (_SYNC_ID); null, solange die Serie noch nicht hochgeladen ist. */
        val syncId: String?,
        val title: String,
        val timeZone: String?,
        val allDay: Boolean,
        val dtStart: Long,
        val rrule: String,
        /** Dauer einer Wiederholung in ms. */
        val duration: Long,
    )

    private fun zoneId(allDay: Boolean, zone: ZoneId) = if (allDay) "UTC" else zone.id

    /** Titel, Ort und Beschreibung – gilt für alle Arten des Speicherns. */
    fun text(form: EventForm): Map<String, Any?> = linkedMapOf(
        Events.TITLE to form.title.trim(),
        Events.EVENT_LOCATION to form.location.trim(),
        Events.DESCRIPTION to form.description.trim(),
    )

    /** Beginn/Ende eines einzelnen Termins (oder einer einzeln geänderten Wiederholung). */
    fun singleTimes(form: EventForm, zone: ZoneId = ZoneId.systemDefault()): Map<String, Any?> = linkedMapOf(
        Events.ALL_DAY to if (form.allDay) 1 else 0,
        // Ganztägig: UTC-Mitternacht, Ende exklusiv (Tag nach dem letzten Tag).
        Events.EVENT_TIMEZONE to zoneId(form.allDay, zone),
        Events.DTSTART to form.startMillis(zone),
        Events.DTEND to form.endMillis(zone),
    )

    /**
     * Beginn, Dauer und Regel einer Serie. Android verlangt bei Serien DURATION statt DTEND, und die
     * Regel muss mitkommen, sonst berechnet der Kalenderspeicher die Wiederholungen falsch
     * (nur noch ein Termin ohne Dauer).
     */
    fun seriesTimes(form: EventForm, start: Long, rrule: String, zone: ZoneId = ZoneId.systemDefault()): Map<String, Any?> =
        linkedMapOf(
            Events.ALL_DAY to if (form.allDay) 1 else 0,
            Events.EVENT_TIMEZONE to zoneId(form.allDay, zone),
            Events.DTSTART to start,
            Events.DTEND to null,
            Events.DURATION to Recurrence.androidDuration(form.allDay, form.endMillis(zone) - form.startMillis(zone)),
            Events.RRULE to rrule,
        )

    /** Verweis einer Ausnahme auf ihre Serie – so, wie es auch die Kalender-App von Android macht. */
    private fun original(series: SeriesRow, instanceStart: Long): Map<String, Any?> = linkedMapOf<String, Any?>(
        Events.CALENDAR_ID to series.calendarId,
        Events.ORIGINAL_ID to series.id,
        Events.ORIGINAL_INSTANCE_TIME to instanceStart,
        Events.ORIGINAL_ALL_DAY to if (series.allDay) 1 else 0,
    ).apply { series.syncId?.let { put(Events.ORIGINAL_SYNC_ID, it) } }

    /** Neue Zeile für "nur diese Wiederholung ändern". */
    fun exception(form: EventForm, series: SeriesRow, instanceStart: Long, zone: ZoneId = ZoneId.systemDefault()) =
        text(form) + singleTimes(form, zone) + original(series, instanceStart)

    /** Neue Zeile für "nur diese Wiederholung löschen": abgesagte Ausnahme mit den Zeiten der Wiederholung. */
    fun cancellation(series: SeriesRow, instanceStart: Long): Map<String, Any?> = linkedMapOf<String, Any?>(
        Events.TITLE to series.title,
        Events.ALL_DAY to if (series.allDay) 1 else 0,
        Events.EVENT_TIMEZONE to (series.timeZone ?: if (series.allDay) "UTC" else ZoneId.systemDefault().id),
        Events.DTSTART to instanceStart,
        Events.DTEND to instanceStart + series.duration,
        Events.STATUS to Events.STATUS_CANCELED,
    ) + original(series, instanceStart)
}
