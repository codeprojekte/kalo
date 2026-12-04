package de.eh.kalo.google

import android.content.Context
import de.eh.kalo.data.AppPrefs
import de.eh.kalo.data.CalendarInfo
import de.eh.kalo.data.CalendarSource
import de.eh.kalo.data.EventDetails
import de.eh.kalo.data.EventForm
import de.eh.kalo.data.EventInstance
import de.eh.kalo.data.Recurrence
import de.eh.kalo.data.RecurrenceScope
import de.eh.kalo.data.SyncMode
import org.json.JSONArray
import org.json.JSONObject
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter

/**
 * Weg 1: Termine direkt über die Google-Kalender-API.
 * Lesen kommt aus dem [GoogleCache] (wird von [GoogleSync] gefüllt); Schreiben geht sofort zu Google.
 */
class GoogleApiSource(context: Context, private val allowNetwork: Boolean) : CalendarSource {
    private val ctx = context.applicationContext
    private val api by lazy { GoogleCalendarApi(ctx) }

    override val mode = SyncMode.GOOGLE_API

    override fun isReady(): Boolean = AppPrefs.googleAccount(ctx) != null

    override fun calendars(): List<CalendarInfo> = GoogleCache.get(ctx)?.calendars.orEmpty()

    override fun instances(from: LocalDate, to: LocalDate, hidden: Set<String>): List<EventInstance> {
        if (!isReady()) return emptyList()
        val cache = GoogleCache.get(ctx)
        if (cache != null && (cache.covers(from, to) || !allowNetwork)) {
            return cache.events.filter { it.calendarId !in hidden }
        }
        if (!allowNetwork) return emptyList()
        // Außerhalb des zwischengespeicherten Zeitraums: direkt bei Google nachfragen.
        val cals = cache?.calendars ?: api.listCalendars()
        return cals.filter { it.id !in hidden }.flatMap { api.listInstances(it, from, to.plusDays(1)) }
    }

    override fun loadEvent(calendarId: String, eventId: String): EventDetails? {
        check(allowNetwork)
        val e = api.getEvent(calendarId, eventId)
        // Abgesagte Wiederholung (z. B. nach einer Änderung anderswo, Zwischenspeicher noch alt).
        if (e.optString("status") == "cancelled") return null
        val (start, allDay) = GoogleCalendarApi.startOf(e) ?: return null
        val end = GoogleCalendarApi.endOf(e)?.first
        val seriesId = e.optString("recurringEventId").ifBlank { null }
        val isSeries = seriesId != null || e.has("recurrence")
        return EventDetails(
            // Bei Serien zeigt die ID auf die ganze Serie, instanceId auf die angetippte Wiederholung.
            id = seriesId ?: e.getString("id"),
            calendarId = calendarId,
            title = e.optString("summary"),
            description = e.optString("description"),
            location = e.optString("location"),
            dtStart = start,
            dtEnd = end,
            allDay = allDay,
            recurring = isSeries,
            reminderMinutes = reminderOf(calendarId, e.optJSONObject("reminders")),
            webLink = e.optString("htmlLink").ifBlank { null },
            instanceId = if (seriesId != null) e.getString("id") else null,
            originalInstanceStart = GoogleCalendarApi.originalStartOf(e)?.first,
        )
    }

    private fun reminderOf(calendarId: String, r: JSONObject?): Int? {
        if (r == null || r.optBoolean("useDefault", true)) {
            return calendars().firstOrNull { it.id == calendarId }?.defaultReminder
        }
        val overrides = r.optJSONArray("overrides") ?: return null
        return (0 until overrides.length()).map { overrides.getJSONObject(it) }
            .filter { it.optString("method") == "popup" }
            .minOfOrNull { it.optInt("minutes") }
    }

    /** Titel, Ort, Beschreibung und Erinnerung; Zeiten nur mit [start] (Ende = Beginn + Dauer im Formular). */
    private fun body(form: EventForm, start: Long? = form.startMillis()) =
        eventBody(form, start = start, switchesType = form.id != null && form.allDay != form.originalAllDay)

    /** Ersetzt im Zwischenspeicher die Einträge mit [removeId] durch [saved]. */
    private fun cacheReplace(calendarId: String, removeId: String, saved: JSONObject?) {
        val cal = calendars().firstOrNull { it.id == calendarId }
        val instance = if (saved != null && cal != null) GoogleCalendarApi.parseInstance(cal, saved) else null
        GoogleCache.update(ctx) { list ->
            list.filterNot { it.calendarId == calendarId && it.eventId == removeId } + listOfNotNull(instance)
        }
        GoogleSync.notifyChanged(ctx)
    }

    /** Nach Änderungen an Serien: alles neu holen – die Wiederholungen rechnet Google aus. */
    private fun refreshCache() {
        runCatching { GoogleSync.syncBlocking(ctx) }.onFailure { GoogleSync.notifyChanged(ctx) }
    }

    private fun recurrenceOf(master: JSONObject): List<String> {
        val r = master.optJSONArray("recurrence") ?: return emptyList()
        return (0 until r.length()).map { r.getString(it) }
    }

    /**
     * Lässt die Serie vor der Wiederholung bei [instanceStart] enden und löscht einzeln geänderte
     * Wiederholungen ab dort, damit sie nicht verwaist stehen bleiben.
     */
    private fun endSeriesBefore(calendarId: String, master: JSONObject, masterAllDay: Boolean, instanceStart: Long) {
        val recurrence = recurrenceOf(master).map {
            if (Recurrence.isRule(it)) Recurrence.endBefore(it, instanceStart, masterAllDay) else it
        }
        api.patchEvent(calendarId, master.getString("id"), JSONObject().put("recurrence", JSONArray(recurrence)))
        api.listSeriesInstances(calendarId, master.getString("id"), timeMin = Instant.ofEpochMilli(instanceStart))
            .filter { (GoogleCalendarApi.originalStartOf(it)?.first ?: Long.MIN_VALUE) >= instanceStart }
            .forEach { api.deleteEvent(calendarId, it.getString("id")) }
    }

    override fun saveEvent(form: EventForm, scope: RecurrenceScope): String {
        check(allowNetwork)
        val calendarId = requireNotNull(form.calendarId) { "Kein Kalender gewählt" }
        if (form.id == null || !form.recurring) {
            val saved = if (form.id == null) api.insertEvent(calendarId, body(form)) else api.patchEvent(calendarId, form.id, body(form))
            val id = saved.getString("id")
            // Zwischenspeicher sofort nachziehen, damit App und Widget den Termin ohne Warten zeigen.
            cacheReplace(calendarId, id, saved)
            return id
        }
        val seriesId = form.id
        when (scope) {
            RecurrenceScope.THIS -> {
                val instanceId = requireNotNull(form.instanceId) { "Diese Wiederholung lässt sich nicht einzeln ändern" }
                val saved = api.patchEvent(calendarId, instanceId, body(form))
                cacheReplace(calendarId, instanceId, saved)
                return instanceId
            }
            RecurrenceScope.FOLLOWING -> {
                val instanceStart = requireNotNull(form.seriesInstanceStart)
                val master = api.getEvent(calendarId, seriesId)
                val (masterStart, masterAllDay) = GoogleCalendarApi.startOf(master) ?: error("Serie ohne Beginn")
                if (instanceStart <= masterStart) return saveEvent(form, RecurrenceScope.ALL)
                val zone = ZoneId.systemDefault()
                // Der neue Teil übernimmt die Regel; EXDATE/RDATE des alten Teils gelten dort nicht.
                val rules = recurrenceOf(master).filter { Recurrence.isRule(it) }.map { rule ->
                    val counted = Recurrence.count(rule)?.let { total ->
                        val before = api.listSeriesInstances(
                            calendarId, seriesId, timeMax = Instant.ofEpochMilli(instanceStart), showDeleted = true,
                        ).count { (GoogleCalendarApi.originalStartOf(it)?.first ?: Long.MAX_VALUE) < instanceStart }
                        Recurrence.withCount(rule, total - before)
                    } ?: rule
                    Recurrence.adaptUntil(counted, form.allDay, zone)
                }
                // Erst den neuen Teil anlegen, dann die alte Serie kürzen: Scheitert das Anlegen,
                // bleibt alles wie es war. Scheitert das Kürzen, wird der neue Teil wieder entfernt.
                val saved = api.insertEvent(calendarId, eventBody(form).put("recurrence", JSONArray(rules)))
                try {
                    endSeriesBefore(calendarId, master, masterAllDay, instanceStart)
                } catch (e: Exception) {
                    runCatching { api.deleteEvent(calendarId, saved.getString("id")) }
                    refreshCache()
                    throw e
                }
                refreshCache()
                return saved.getString("id")
            }
            RecurrenceScope.ALL -> {
                val patch = if (form.timesChanged()) {
                    val master = api.getEvent(calendarId, seriesId)
                    val (masterStart, masterAllDay) = GoogleCalendarApi.startOf(master) ?: error("Serie ohne Beginn")
                    body(form, start = form.shiftedSeriesStart(masterStart)).apply {
                        if (masterAllDay != form.allDay) {
                            val zone = ZoneId.systemDefault()
                            put("recurrence", JSONArray(recurrenceOf(master).map {
                                if (Recurrence.isRule(it)) Recurrence.adaptUntil(it, form.allDay, zone) else it
                            }))
                        }
                    }
                } else {
                    body(form, start = null)
                }
                try {
                    api.patchEvent(calendarId, seriesId, patch)
                } finally {
                    refreshCache()
                }
                return seriesId
            }
        }
    }

    override fun deleteEvent(form: EventForm, scope: RecurrenceScope) {
        check(allowNetwork)
        val calendarId = form.calendarId ?: return
        val id = form.id ?: return
        if (!form.recurring) {
            api.deleteEvent(calendarId, id)
            cacheReplace(calendarId, id, null)
            return
        }
        when (scope) {
            RecurrenceScope.THIS -> {
                // Google sagt die Wiederholung ab; die Serie bleibt bestehen.
                val instanceId = requireNotNull(form.instanceId) { "Diese Wiederholung lässt sich nicht einzeln löschen" }
                api.deleteEvent(calendarId, instanceId)
                cacheReplace(calendarId, instanceId, null)
            }
            RecurrenceScope.FOLLOWING -> {
                val instanceStart = requireNotNull(form.seriesInstanceStart)
                val master = api.getEvent(calendarId, id)
                val (masterStart, masterAllDay) = GoogleCalendarApi.startOf(master) ?: error("Serie ohne Beginn")
                if (instanceStart <= masterStart) {
                    deleteEvent(form, RecurrenceScope.ALL)
                    return
                }
                try {
                    endSeriesBefore(calendarId, master, masterAllDay, instanceStart)
                } finally {
                    refreshCache()
                }
            }
            RecurrenceScope.ALL -> {
                api.deleteEvent(calendarId, id)
                // Serien-Wiederholungen haben IDs der Form "<serie>_<zeitpunkt>".
                GoogleCache.update(ctx) { list -> withoutEvent(list, calendarId, id) }
                GoogleSync.notifyChanged(ctx)
            }
        }
    }

    companion object {
        /** RFC 3339 mit Sekunden, z. B. "2026-12-18T19:00:00+01:00" – Google ist da streng. */
        private val rfc3339 = DateTimeFormatter.ISO_OFFSET_DATE_TIME

        /**
         * "start"/"end"-Objekt für Google. Ganztägig: nur "date" (ms = UTC-Mitternacht), sonst
         * "dateTime" mit Zeitzone. [clearOther]: das jeweils andere Feld ausdrücklich leeren – nur
         * nötig, wenn ein bestehender Termin zwischen ganztägig und mit Uhrzeit wechselt.
         */
        internal fun timeJson(ms: Long, allDay: Boolean, zone: ZoneId, clearOther: Boolean = false): JSONObject {
            val instant = Instant.ofEpochMilli(ms)
            return if (allDay) {
                JSONObject().put("date", instant.atZone(ZoneOffset.UTC).toLocalDate().toString()).apply {
                    if (clearOther) put("dateTime", JSONObject.NULL)
                }
            } else {
                JSONObject().put("dateTime", rfc3339.format(instant.atZone(zone).toOffsetDateTime()))
                    .put("timeZone", zone.id).apply {
                        if (clearOther) put("date", JSONObject.NULL)
                    }
            }
        }

        /**
         * Request-Body für Anlegen/Ändern eines Termins bei Google: Titel, Ort, Beschreibung, Erinnerung
         * und – nur mit [start] – Beginn und Ende (Ende = Beginn + Dauer im Formular).
         * [switchesType]: bestehender Termin wechselt zwischen ganztägig und mit Uhrzeit.
         */
        internal fun eventBody(
            form: EventForm,
            zone: ZoneId = ZoneId.systemDefault(),
            start: Long? = form.startMillis(zone),
            switchesType: Boolean = false,
        ): JSONObject = JSONObject().apply {
            put("summary", form.title.trim())
            put("location", form.location.trim())
            put("description", form.description.trim())
            if (start != null) {
                // Ganztägig: Ende exklusiv (Tag nach dem letzten Tag).
                put("start", timeJson(start, form.allDay, zone, switchesType))
                put("end", timeJson(start + (form.endMillis(zone) - form.startMillis(zone)), form.allDay, zone, switchesType))
            }
            put("reminders", JSONObject().apply {
                put("useDefault", false)
                put("overrides", JSONArray().apply {
                    form.reminderMinutes?.let { put(JSONObject().put("method", "popup").put("minutes", it)) }
                })
            })
        }

        /**
         * Entfernt einen gelöschten Termin aus der Liste, bei Serien auch alle Wiederholungen
         * (deren IDs haben die Form "<serie>_<zeitpunkt>").
         */
        internal fun withoutEvent(list: List<EventInstance>, calendarId: String, eventId: String): List<EventInstance> =
            list.filterNot { it.calendarId == calendarId && (it.eventId == eventId || it.eventId.startsWith(eventId + "_")) }
    }
}
