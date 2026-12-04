package de.eh.kalo.data

import android.content.Context
import de.eh.kalo.google.GoogleApiSource
import java.time.LocalDate

/** Wie die App mit Google synchronisiert – in den Einstellungen wählbar. */
enum class SyncMode {
    /** Weg 2: über den Android-Kalenderspeicher, den das Google-Konto des Geräts abgleicht. */
    DEVICE,

    /** Weg 1: direkt über die Google-Kalender-API, mit eigener Anmeldung (OAuth). */
    GOOGLE_API,
}

/** Gemeinsame Schnittstelle beider Synchronisierungswege. */
interface CalendarSource {
    val mode: SyncMode

    /** true, wenn die Quelle benutzbar ist (Berechtigung erteilt bzw. bei Google angemeldet). */
    fun isReady(): Boolean

    fun calendars(): List<CalendarInfo>

    /** Alle Terminvorkommen, die die Tage [from]..[to] (jeweils einschließlich) berühren. */
    fun instances(from: LocalDate, to: LocalDate, hidden: Set<String>): List<EventInstance>

    fun loadEvent(calendarId: String, eventId: String): EventDetails?

    /**
     * Speichert den Termin und gibt seine ID zurück.
     * Bei Serien ([EventForm.recurring]) bestimmt [scope], welche Wiederholungen sich ändern.
     */
    fun saveEvent(form: EventForm, scope: RecurrenceScope = RecurrenceScope.ALL): String

    /** Löscht den Termin; bei Serien je nach [scope] eine, die folgenden oder alle Wiederholungen. */
    fun deleteEvent(form: EventForm, scope: RecurrenceScope = RecurrenceScope.ALL)

    /** Termine nach Tag gruppiert; ganztägige zuerst, dann nach Beginn. */
    fun eventsByDay(from: LocalDate, to: LocalDate, hidden: Set<String>): Map<LocalDate, List<EventInstance>> {
        val map = HashMap<LocalDate, MutableList<EventInstance>>()
        for (ev in instances(from, to, hidden)) {
            for (day in ev.days()) {
                if (day.isBefore(from) || day.isAfter(to)) continue
                map.getOrPut(day) { mutableListOf() } += ev
            }
        }
        return map.mapValues { (_, list) -> list.sortedWith(compareBy({ !it.allDay }, { it.begin }, { it.title })) }
    }

    companion object {
        /**
         * Die aktuell eingestellte Quelle.
         * [allowNetwork] = false (z. B. im Widget): bei Google-API nur den lokalen Zwischenspeicher lesen.
         */
        fun current(context: Context, allowNetwork: Boolean): CalendarSource =
            when (AppPrefs.syncMode(context)) {
                SyncMode.DEVICE -> CalendarRepository(context)
                SyncMode.GOOGLE_API -> GoogleApiSource(context, allowNetwork)
            }
    }
}
