package de.eh.kalo.google

import de.eh.kalo.data.EventInstance
import java.time.LocalDate
import java.time.ZoneId

/**
 * Arbeitet die Änderungen eines inkrementellen Abgleichs (Google-`syncToken`) in die
 * zwischengespeicherten Termine eines Kalenders ein. Ohne Android- und JSON-Abhängigkeiten,
 * damit es sich per Unit-Test prüfen lässt.
 */
object GoogleChanges {

    /** Eine von Google gemeldete Änderung (Abfrage mit `singleEvents=false`). */
    data class Change(
        val id: String,
        /** Bei einer geänderten oder gelöschten Ausnahme einer Serie: die ID der Serie. */
        val recurringEventId: String? = null,
        /** true, wenn es der Hauptdatensatz einer Serie ist (hat `recurrence`). */
        val isSeriesMaster: Boolean = false,
        /** gelöscht bzw. abgesagt (`status = cancelled`) */
        val cancelled: Boolean = false,
        /** Der geänderte Einzeltermin als Vorkommen – null, wenn er nicht angezeigt wird (z. B. abgelehnt). */
        val instance: EventInstance? = null,
    ) {
        val seriesId: String? get() = recurringEventId ?: id.takeIf { isSeriesMaster }
    }

    /**
     * Liefert die neuen Termine des Kalenders [calendarId].
     *
     * - Einzeltermine werden ersetzt bzw. entfernt (gelöscht, abgelehnt oder außerhalb von [from]..[to]).
     * - Bei Serien (Hauptdatensatz oder Ausnahme) werden alle Vorkommen der Serie über [fetchSeries]
     *   neu geholt; Google rechnet die Wiederholungen aus, die App muss das nicht selbst können.
     *   Ist der Hauptdatensatz gelöscht, verschwinden alle Vorkommen.
     */
    fun apply(
        events: List<EventInstance>,
        calendarId: String,
        changes: List<Change>,
        from: LocalDate,
        to: LocalDate,
        fetchSeries: (seriesId: String) -> List<EventInstance>,
        zone: ZoneId = ZoneId.systemDefault(),
    ): List<EventInstance> {
        if (changes.isEmpty()) return events
        val singles = changes.filter { it.seriesId == null }.associateBy { it.id } // letzte Meldung gilt
        val series = changes.mapNotNull { it.seriesId }.toSet()
        val deletedSeries = changes.filter { it.isSeriesMaster && it.cancelled }.map { it.id }.toSet()

        fun inSeries(e: EventInstance) = series.any { e.eventId == it || e.eventId.startsWith(it + "_") }

        val result = events.filterNot { it.calendarId == calendarId && (it.eventId in singles || inSeries(it)) }
            .toMutableList()
        for (c in singles.values) {
            val inst = c.instance ?: continue
            if (c.cancelled) continue
            if (inst.days(zone).any { !it.isBefore(from) && !it.isAfter(to) }) result += inst
        }
        for (id in series) {
            if (id in deletedSeries) continue
            result += fetchSeries(id)
        }
        return result
    }
}
