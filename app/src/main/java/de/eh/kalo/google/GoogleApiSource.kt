package de.eh.kalo.google

import android.content.Context
import de.eh.kalo.data.AppPrefs
import de.eh.kalo.data.CalendarInfo
import de.eh.kalo.data.CalendarSource
import de.eh.kalo.data.EventDetails
import de.eh.kalo.data.EventForm
import de.eh.kalo.data.EventInstance
import de.eh.kalo.data.SyncMode
import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId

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
        val (start, allDay) = GoogleCalendarApi.startOf(e) ?: return null
        val end = GoogleCalendarApi.endOf(e)?.first
        val seriesId = e.optString("recurringEventId").ifBlank { null }
        val isSeries = seriesId != null || e.has("recurrence")
        return EventDetails(
            // Bei Serien zeigt die ID auf die ganze Serie – Löschen entfernt also alle Wiederholungen,
            // genau wie bei Weg 2.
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

    override fun saveEvent(form: EventForm): String {
        check(allowNetwork)
        val calendarId = requireNotNull(form.calendarId) { "Kein Kalender gewählt" }
        val body = eventBody(form)
        val saved = if (form.id == null) api.insertEvent(calendarId, body) else api.patchEvent(calendarId, form.id, body)
        val id = saved.getString("id")

        // Zwischenspeicher sofort nachziehen, damit App und Widget den Termin ohne Warten zeigen.
        val cal = calendars().firstOrNull { it.id == calendarId }
        val instance = cal?.let { GoogleCalendarApi.parseInstance(it, saved) }
        GoogleCache.update(ctx) { list ->
            list.filterNot { it.calendarId == calendarId && it.eventId == id } + listOfNotNull(instance)
        }
        GoogleSync.notifyChanged(ctx)
        return id
    }

    override fun deleteEvent(calendarId: String, eventId: String) {
        check(allowNetwork)
        api.deleteEvent(calendarId, eventId)
        GoogleCache.update(ctx) { list -> withoutEvent(list, calendarId, eventId) }
        GoogleSync.notifyChanged(ctx)
    }

    companion object {
        /** Request-Body für Anlegen/Ändern eines Termins bei Google. */
        internal fun eventBody(form: EventForm, zone: ZoneId = ZoneId.systemDefault()): JSONObject = JSONObject().apply {
            put("summary", form.title.trim())
            put("location", form.location.trim())
            put("description", form.description.trim())
            if (form.allDay) {
                // Ganztägig: Ende exklusiv (Tag nach dem letzten Tag).
                put("start", JSONObject().put("date", form.startDate.toString()).put("dateTime", JSONObject.NULL))
                put("end", JSONObject().put("date", form.endDate.plusDays(1).toString()).put("dateTime", JSONObject.NULL))
            } else {
                fun time(d: LocalDate, t: LocalTime) = JSONObject()
                    .put("dateTime", LocalDateTime.of(d, t).atZone(zone).toOffsetDateTime().toString())
                    .put("timeZone", zone.id)
                    .put("date", JSONObject.NULL)
                put("start", time(form.startDate, form.startTime))
                put("end", time(form.endDate, form.endTime))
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
