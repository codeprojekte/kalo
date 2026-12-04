package de.eh.kalo.google

import android.app.PendingIntent
import android.content.Context
import de.eh.kalo.data.AppPrefs
import de.eh.kalo.data.CalendarInfo
import de.eh.kalo.data.EventInstance
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.time.Instant
import java.time.LocalDate
import java.time.OffsetDateTime
import java.time.ZoneOffset

/** Schmaler Client für die Google-Kalender-REST-API v3. Alle Aufrufe blockieren – nur im Hintergrund nutzen. */
class GoogleCalendarApi(private val context: Context, initialToken: String? = null) {

    /** Google verlangt eine (erneute) Bestätigung durch den Nutzer. */
    class AuthRequired(val intent: PendingIntent?, message: String = "Google-Anmeldung erforderlich") :
        IOException(message)

    class ApiError(val code: Int, message: String) : IOException(message)

    private var token: String? = initialToken

    private fun token(): String {
        token?.let { return it }
        return when (val o = GoogleAuth.authorizeBlocking(context)) {
            is GoogleAuth.Outcome.Token -> {
                AppPrefs.setGoogleAuthNeeded(context, false)
                o.accessToken.also { token = it }
            }
            is GoogleAuth.Outcome.NeedsUser -> {
                AppPrefs.setGoogleAuthNeeded(context, true)
                throw AuthRequired(o.intent)
            }
            is GoogleAuth.Outcome.Failed -> throw IOException(o.message)
        }
    }

    private fun enc(s: String) = URLEncoder.encode(s, "UTF-8")

    private fun call(method: String, path: String, query: Map<String, String> = emptyMap(), body: JSONObject? = null): JSONObject? {
        val qs = if (query.isEmpty()) "" else query.entries.joinToString("&", prefix = "?") { "${enc(it.key)}=${enc(it.value)}" }
        for (attempt in 0..1) {
            val t = token()
            val conn = URL(BASE + path + qs).openConnection() as HttpURLConnection
            try {
                conn.connectTimeout = 15_000
                conn.readTimeout = 30_000
                // HttpURLConnection kennt kein PATCH – Google akzeptiert dafür diesen Header.
                if (method == "PATCH") {
                    conn.requestMethod = "POST"
                    conn.setRequestProperty("X-HTTP-Method-Override", "PATCH")
                } else {
                    conn.requestMethod = method
                }
                conn.setRequestProperty("Authorization", "Bearer $t")
                conn.setRequestProperty("Accept", "application/json")
                if (body != null) {
                    conn.doOutput = true
                    conn.setRequestProperty("Content-Type", "application/json; charset=utf-8")
                    conn.outputStream.use { it.write(body.toString().toByteArray()) }
                }
                val code = conn.responseCode
                if (code == 401 && attempt == 0) {
                    GoogleAuth.clearTokenBlocking(context, t)
                    token = null
                    continue
                }
                if (code == 204 || (code == 410 && method == "DELETE")) return null
                if (code >= 400) {
                    val err = conn.errorStream?.bufferedReader()?.use { it.readText() }.orEmpty()
                    val msg = errorMessage(err)
                    if (code == 401) {
                        AppPrefs.setGoogleAuthNeeded(context, true)
                        throw AuthRequired(null)
                    }
                    throw ApiError(code, "Google-API-Fehler $code${msg?.let { ": $it" } ?: ""}")
                }
                val text = conn.inputStream.bufferedReader().use { it.readText() }
                return if (text.isBlank()) null else JSONObject(text)
            } finally {
                conn.disconnect()
            }
        }
        throw AuthRequired(null)
    }

    // ---------------- Kalender ----------------

    fun listCalendars(): List<CalendarInfo> {
        val account = AppPrefs.googleAccount(context).orEmpty()
        val result = mutableListOf<CalendarInfo>()
        var page: String? = null
        do {
            val q = mutableMapOf("maxResults" to "250")
            page?.let { q["pageToken"] = it }
            val json = call("GET", "/users/me/calendarList", q) ?: break
            val items = json.optJSONArray("items") ?: JSONArray()
            for (i in 0 until items.length()) {
                val c = items.getJSONObject(i)
                if (c.optBoolean("deleted")) continue
                val role = c.optString("accessRole")
                val defaults = c.optJSONArray("defaultReminders")
                val defaultReminder = (0 until (defaults?.length() ?: 0))
                    .map { defaults!!.getJSONObject(it) }
                    .filter { it.optString("method") == "popup" }
                    .minOfOrNull { it.optInt("minutes") }
                result += CalendarInfo(
                    id = c.getString("id"),
                    name = c.optString("summaryOverride").ifBlank { c.optString("summary") }.ifBlank { "(ohne Namen)" },
                    accountName = account,
                    accountType = CalendarInfo.GOOGLE_ACCOUNT_TYPE,
                    color = parseColor(c.optString("backgroundColor"), DEFAULT_COLOR),
                    writable = role == "owner" || role == "writer",
                    isPrimary = c.optBoolean("primary"),
                    defaultReminder = defaultReminder,
                )
            }
            page = json.optString("nextPageToken").ifBlank { null }
        } while (page != null)
        return result.sortedWith(compareBy({ !it.isPrimary }, { !it.writable }, { it.name.lowercase() }))
    }

    // ---------------- Termine ----------------

    /** Alle Vorkommen (Serien aufgelöst) zwischen [from] (inkl.) und [toExclusive]. */
    fun listInstances(cal: CalendarInfo, from: LocalDate, toExclusive: LocalDate): List<EventInstance> {
        val result = mutableListOf<EventInstance>()
        var page: String? = null
        do {
            val q = mutableMapOf(
                "singleEvents" to "true",
                "showDeleted" to "false",
                "maxResults" to "2500",
                "timeMin" to from.minusDays(1).atStartOfDay(ZoneOffset.UTC).toInstant().toString(),
                "timeMax" to toExclusive.plusDays(1).atStartOfDay(ZoneOffset.UTC).toInstant().toString(),
            )
            page?.let { q["pageToken"] = it }
            val json = call("GET", "/calendars/${enc(cal.id)}/events", q) ?: break
            val items = json.optJSONArray("items") ?: JSONArray()
            for (i in 0 until items.length()) parseInstance(cal, items.getJSONObject(i))?.let { result += it }
            page = json.optString("nextPageToken").ifBlank { null }
        } while (page != null)
        return result
    }

    // ---------------- Inkrementeller Abgleich (syncToken) ----------------

    /**
     * Holt einen Start-Token für den inkrementellen Abgleich. Google gibt ihn nur für Abfragen ohne
     * Zeitfenster heraus; deshalb werden alle Seiten durchgeblättert, aber dank `fields` ohne Termindaten.
     */
    fun fetchSyncToken(cal: CalendarInfo): String? {
        var page: String? = null
        do {
            val q = mutableMapOf(
                "singleEvents" to "false",
                "showDeleted" to "false",
                "maxResults" to "2500",
                "fields" to "nextPageToken,nextSyncToken",
            )
            page?.let { q["pageToken"] = it }
            val json = call("GET", "/calendars/${enc(cal.id)}/events", q) ?: return null
            json.optString("nextSyncToken").ifBlank { null }?.let { return it }
            page = json.optString("nextPageToken").ifBlank { null }
        } while (page != null)
        return null
    }

    /**
     * Alle Änderungen seit [syncToken] und der neue Token. Ist der Token abgelaufen, wirft Google
     * 410 Gone ([ApiError] mit `code == 410`) – dann ist ein voller Abgleich nötig.
     */
    fun listChanges(cal: CalendarInfo, syncToken: String): Pair<List<GoogleChanges.Change>, String?> {
        val result = mutableListOf<GoogleChanges.Change>()
        var page: String? = null
        do {
            val q = mutableMapOf(
                "singleEvents" to "false",
                "maxResults" to "2500",
                "syncToken" to syncToken,
                "fields" to "nextPageToken,nextSyncToken,items($EVENT_FIELDS)",
            )
            page?.let { q["pageToken"] = it }
            val json = call("GET", "/calendars/${enc(cal.id)}/events", q) ?: break
            val items = json.optJSONArray("items") ?: JSONArray()
            for (i in 0 until items.length()) {
                val e = items.getJSONObject(i)
                result += GoogleChanges.Change(
                    id = e.getString("id"),
                    recurringEventId = e.optString("recurringEventId").ifBlank { null },
                    isSeriesMaster = e.has("recurrence"),
                    cancelled = e.optString("status") == "cancelled",
                    instance = parseInstance(cal, e),
                )
            }
            json.optString("nextSyncToken").ifBlank { null }?.let { return result to it }
            page = json.optString("nextPageToken").ifBlank { null }
        } while (page != null)
        return result to null
    }

    /** Alle Vorkommen einer Serie im Zeitfenster; leer, wenn es die Serie nicht mehr gibt. */
    fun listSeriesInstances(cal: CalendarInfo, seriesId: String, from: LocalDate, toExclusive: LocalDate): List<EventInstance> {
        val result = mutableListOf<EventInstance>()
        var page: String? = null
        do {
            val q = mutableMapOf(
                "showDeleted" to "false",
                "maxResults" to "2500",
                "timeMin" to from.minusDays(1).atStartOfDay(ZoneOffset.UTC).toInstant().toString(),
                "timeMax" to toExclusive.plusDays(1).atStartOfDay(ZoneOffset.UTC).toInstant().toString(),
                "fields" to "nextPageToken,items($EVENT_FIELDS)",
            )
            page?.let { q["pageToken"] = it }
            val json = try {
                call("GET", "/calendars/${enc(cal.id)}/events/${enc(seriesId)}/instances", q)
            } catch (e: ApiError) {
                if (e.code == 404 || e.code == 410) return emptyList() else throw e
            } ?: break
            val items = json.optJSONArray("items") ?: JSONArray()
            for (i in 0 until items.length()) parseInstance(cal, items.getJSONObject(i))?.let { result += it }
            page = json.optString("nextPageToken").ifBlank { null }
        } while (page != null)
        return result
    }

    /**
     * Die Wiederholungen einer Serie als Rohdaten, optional begrenzt auf [timeMin, timeMax).
     * [showDeleted]: auch einzeln gelöschte Wiederholungen liefern (Status "cancelled").
     */
    fun listSeriesInstances(
        calendarId: String, seriesId: String, timeMin: Instant? = null, timeMax: Instant? = null, showDeleted: Boolean = false,
    ): List<JSONObject> {
        val result = mutableListOf<JSONObject>()
        var page: String? = null
        do {
            val q = mutableMapOf("maxResults" to "2500", "showDeleted" to showDeleted.toString())
            timeMin?.let { q["timeMin"] = it.toString() }
            timeMax?.let { q["timeMax"] = it.toString() }
            page?.let { q["pageToken"] = it }
            val json = call("GET", "/calendars/${enc(calendarId)}/events/${enc(seriesId)}/instances", q) ?: break
            val items = json.optJSONArray("items") ?: JSONArray()
            for (i in 0 until items.length()) result += items.getJSONObject(i)
            page = json.optString("nextPageToken").ifBlank { null }
        } while (page != null)
        return result
    }

    fun getEvent(calendarId: String, eventId: String): JSONObject =
        call("GET", "/calendars/${enc(calendarId)}/events/${enc(eventId)}") ?: throw ApiError(404, "Termin nicht gefunden")

    fun insertEvent(calendarId: String, body: JSONObject): JSONObject =
        call("POST", "/calendars/${enc(calendarId)}/events", body = body) ?: throw ApiError(500, "Leere Antwort")

    fun patchEvent(calendarId: String, eventId: String, body: JSONObject): JSONObject =
        call("PATCH", "/calendars/${enc(calendarId)}/events/${enc(eventId)}", body = body)
            ?: throw ApiError(500, "Leere Antwort")

    fun deleteEvent(calendarId: String, eventId: String) {
        try {
            call("DELETE", "/calendars/${enc(calendarId)}/events/${enc(eventId)}")
        } catch (e: ApiError) {
            if (e.code != 404) throw e // schon weg – auch gut
        }
    }

    companion object {
        /**
         * Fehlertext aus Googles Antwort. "Bad Request" allein hilft nicht weiter – deshalb kommen
         * Grund und Details aus "errors" dazu, z. B. "Bad Request (invalid: Invalid start time.)".
         */
        internal fun errorMessage(body: String): String? {
            val error = runCatching { JSONObject(body).getJSONObject("error") }.getOrNull() ?: return null
            val main = error.optString("message").ifBlank { null }
            val first = error.optJSONArray("errors")?.optJSONObject(0)
            val detail = first?.let { e ->
                listOf(e.optString("reason"), e.optString("message").takeIf { it != main })
                    .filter { !it.isNullOrBlank() }.joinToString(": ").ifBlank { null }
            }
            return when {
                main == null -> detail
                detail == null -> main
                else -> "$main ($detail)"
            }
        }

        private const val BASE = "https://www.googleapis.com/calendar/v3"
        private const val DEFAULT_COLOR = 0xFF039BE5.toInt()

        /** Felder, die [parseInstance] und der Abgleich brauchen – spart Datenvolumen. */
        private const val EVENT_FIELDS =
            "id,status,summary,start,end,colorId,location,htmlLink,recurringEventId,recurrence,attendees(self,responseStatus)"

        /** Termin-Farben von Google (colorId 1–11). */
        private val EVENT_COLORS = mapOf(
            "1" to "#7986CB", "2" to "#33B679", "3" to "#8E24AA", "4" to "#E67C73", "5" to "#F6BF26",
            "6" to "#F4511E", "7" to "#039BE5", "8" to "#616161", "9" to "#3F51B5", "10" to "#0B8043",
            "11" to "#D50000",
        )

        /**
         * Farbe aus "#RRGGBB" oder "#AARRGGBB" (so liefert Google sie). Bewusst ohne android.graphics.Color,
         * damit die Umrechnung in Unit-Tests ohne Android läuft.
         */
        internal fun parseColor(hex: String?, fallback: Int): Int {
            val h = hex?.trim()?.takeIf { it.startsWith("#") }?.substring(1) ?: return fallback
            if (h.isEmpty() || !h.all { it in '0'..'9' || it in 'a'..'f' || it in 'A'..'F' }) return fallback
            return when (h.length) {
                6 -> (0xFF000000L or h.toLong(16)).toInt()
                8 -> h.toLong(16).toInt()
                else -> fallback
            }
        }

        /** Beginn/Ende eines "start"/"end"-Objekts in ms; ganztägig → UTC-Mitternacht. */
        private fun parseTime(o: JSONObject?): Pair<Long, Boolean>? {
            if (o == null) return null
            o.optString("date").takeIf { it.isNotBlank() }?.let {
                return LocalDate.parse(it).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli() to true
            }
            o.optString("dateTime").takeIf { it.isNotBlank() }?.let {
                return OffsetDateTime.parse(it).toInstant().toEpochMilli() to false
            }
            return null
        }

        fun parseInstance(cal: CalendarInfo, e: JSONObject): EventInstance? {
            if (e.optString("status") == "cancelled") return null
            val attendees = e.optJSONArray("attendees")
            if (attendees != null) {
                for (i in 0 until attendees.length()) {
                    val a = attendees.getJSONObject(i)
                    if (a.optBoolean("self") && a.optString("responseStatus") == "declined") return null
                }
            }
            val (begin, allDay) = parseTime(e.optJSONObject("start")) ?: return null
            val end = parseTime(e.optJSONObject("end"))?.first ?: begin
            return EventInstance(
                eventId = e.getString("id"),
                title = e.optString("summary").ifBlank { "(ohne Titel)" },
                begin = begin,
                end = maxOf(begin, end),
                allDay = allDay,
                calendarId = cal.id,
                color = EVENT_COLORS[e.optString("colorId")]?.let { parseColor(it, cal.color) } ?: cal.color,
                location = e.optString("location").ifBlank { null },
                webLink = e.optString("htmlLink").ifBlank { null },
            )
        }

        fun startOf(e: JSONObject): Pair<Long, Boolean>? = parseTime(e.optJSONObject("start"))
        /** Ursprünglicher Beginn einer Wiederholung laut Serie (auch wenn sie verschoben wurde). */
        fun originalStartOf(e: JSONObject): Pair<Long, Boolean>? = parseTime(e.optJSONObject("originalStartTime"))
        fun endOf(e: JSONObject): Pair<Long, Boolean>? = parseTime(e.optJSONObject("end"))
    }
}
