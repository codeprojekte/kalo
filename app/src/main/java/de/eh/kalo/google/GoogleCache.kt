package de.eh.kalo.google

import android.content.Context
import de.eh.kalo.data.CalendarInfo
import de.eh.kalo.data.EventInstance
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.time.LocalDate

/**
 * Lokaler Zwischenspeicher für Weg 1: Kalender und Termine eines Zeitfensters (einige Monate zurück,
 * gut ein Jahr voraus). Das Widget liest nur hieraus, damit es ohne Netz sofort zeichnen kann.
 */
object GoogleCache {
    data class Snapshot(
        val from: LocalDate,
        /** letzter Tag (inklusive) */
        val to: LocalDate,
        val calendars: List<CalendarInfo>,
        val events: List<EventInstance>,
        /** Google-`syncToken` je Kalender-ID für den inkrementellen Abgleich (siehe [GoogleSync]). */
        val syncTokens: Map<String, String> = emptyMap(),
    ) {
        fun covers(a: LocalDate, b: LocalDate) = !a.isBefore(from) && !b.isAfter(to)
    }

    @Volatile private var memory: Snapshot? = null
    private val lock = Any()

    private fun file(context: Context) = File(context.applicationContext.filesDir, "google_cache.json")

    fun get(context: Context): Snapshot? {
        memory?.let { return it }
        synchronized(lock) {
            memory?.let { return it }
            val f = file(context)
            if (!f.exists()) return null
            return runCatching { decode(JSONObject(f.readText())) }.getOrNull()?.also { memory = it }
        }
    }

    fun put(context: Context, snapshot: Snapshot) = synchronized(lock) {
        memory = snapshot
        val f = file(context)
        val tmp = File(f.parentFile, f.name + ".tmp")
        tmp.writeText(encode(snapshot).toString())
        tmp.renameTo(f)
    }

    /** Ändert die Termine im Speicher (z. B. direkt nach dem Speichern eines Termins). */
    fun update(context: Context, transform: (List<EventInstance>) -> List<EventInstance>) = synchronized(lock) {
        val s = get(context) ?: return@synchronized
        put(context, s.copy(events = transform(s.events)))
    }

    fun clear(context: Context) = synchronized(lock) {
        memory = null
        file(context).delete()
    }

    // ---------------- JSON (internal für Unit-Tests) ----------------

    internal fun encode(s: Snapshot) = JSONObject().apply {
        put("from", s.from.toString())
        put("to", s.to.toString())
        put("calendars", JSONArray().apply {
            s.calendars.forEach { c ->
                put(JSONObject().apply {
                    put("id", c.id); put("name", c.name); put("account", c.accountName)
                    put("type", c.accountType); put("color", c.color); put("writable", c.writable)
                    put("primary", c.isPrimary); c.defaultReminder?.let { put("reminder", it) }
                })
            }
        })
        put("syncTokens", JSONObject().apply { s.syncTokens.forEach { (cal, t) -> put(cal, t) } })
        put("events", JSONArray().apply {
            s.events.forEach { e ->
                put(JSONObject().apply {
                    put("id", e.eventId); put("title", e.title); put("begin", e.begin); put("end", e.end)
                    put("allDay", e.allDay); put("cal", e.calendarId); put("color", e.color)
                    e.location?.let { put("loc", it) }; e.webLink?.let { put("link", it) }
                })
            }
        })
    }

    internal fun decode(o: JSONObject): Snapshot {
        val cals = o.getJSONArray("calendars")
        val evs = o.getJSONArray("events")
        val tokens = o.optJSONObject("syncTokens")
        return Snapshot(
            from = LocalDate.parse(o.getString("from")),
            to = LocalDate.parse(o.getString("to")),
            calendars = (0 until cals.length()).map { i ->
                val c = cals.getJSONObject(i)
                CalendarInfo(
                    id = c.getString("id"), name = c.getString("name"), accountName = c.optString("account"),
                    accountType = c.optString("type"), color = c.getInt("color"), writable = c.getBoolean("writable"),
                    isPrimary = c.optBoolean("primary"),
                    defaultReminder = if (c.has("reminder")) c.getInt("reminder") else null,
                )
            },
            events = (0 until evs.length()).map { i ->
                val e = evs.getJSONObject(i)
                EventInstance(
                    eventId = e.getString("id"), title = e.getString("title"), begin = e.getLong("begin"),
                    end = e.getLong("end"), allDay = e.getBoolean("allDay"), calendarId = e.getString("cal"),
                    color = e.getInt("color"), location = e.optString("loc").ifBlank { null },
                    webLink = e.optString("link").ifBlank { null },
                )
            },
            // Ältere Cache-Dateien haben keine Token – dann folgt einmal ein voller Abgleich.
            syncTokens = tokens?.keys()?.asSequence()?.associateWith { tokens.getString(it) }.orEmpty(),
        )
    }
}
