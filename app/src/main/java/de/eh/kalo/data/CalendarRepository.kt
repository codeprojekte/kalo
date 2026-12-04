package de.eh.kalo.data

import android.Manifest
import android.accounts.Account
import android.content.ContentResolver
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.content.pm.PackageManager
import android.os.Bundle
import android.provider.CalendarContract
import android.provider.CalendarContract.Calendars
import android.provider.CalendarContract.Events
import android.provider.CalendarContract.Instances
import android.provider.CalendarContract.Reminders
import androidx.core.content.ContextCompat
import java.time.LocalDate
import java.time.ZoneId

/**
 * Liest und schreibt Termine im Android-Kalenderspeicher (CalendarContract).
 *
 * Synchronisierung mit Google: Ist auf dem Gerät ein Google-Konto mit aktivierter
 * Kalender-Synchronisierung eingerichtet, gleicht Android diesen Speicher selbstständig in
 * beide Richtungen mit Google ab. Alles, was wir hier in einen Google-Kalender schreiben,
 * landet also bei Google – und umgekehrt.
 */
class CalendarRepository(context: Context) : CalendarSource {
    override val mode = SyncMode.DEVICE

    private val ctx = context.applicationContext
    private val cr: ContentResolver = ctx.contentResolver

    override fun isReady(): Boolean = hasPermission()

    fun hasPermission(): Boolean =
        listOf(Manifest.permission.READ_CALENDAR, Manifest.permission.WRITE_CALENDAR).all {
            ContextCompat.checkSelfPermission(ctx, it) == PackageManager.PERMISSION_GRANTED
        }

    override fun calendars(): List<CalendarInfo> {
        if (!hasPermission()) return emptyList()
        val projection = arrayOf(
            Calendars._ID, Calendars.CALENDAR_DISPLAY_NAME, Calendars.ACCOUNT_NAME, Calendars.ACCOUNT_TYPE,
            Calendars.CALENDAR_COLOR, Calendars.CALENDAR_ACCESS_LEVEL, Calendars.IS_PRIMARY,
        )
        val result = mutableListOf<CalendarInfo>()
        cr.query(
            Calendars.CONTENT_URI, projection, "${Calendars.SYNC_EVENTS}=1", null,
            "${Calendars.ACCOUNT_NAME} ASC, ${Calendars.IS_PRIMARY} DESC, ${Calendars.CALENDAR_DISPLAY_NAME} ASC",
        )?.use { c ->
            while (c.moveToNext()) {
                result += CalendarInfo(
                    id = c.getLong(0).toString(),
                    name = c.getString(1) ?: "(ohne Namen)",
                    accountName = c.getString(2) ?: "",
                    accountType = c.getString(3) ?: "",
                    color = c.getInt(4),
                    writable = c.getInt(5) >= Calendars.CAL_ACCESS_CONTRIBUTOR,
                    isPrimary = c.getInt(6) == 1,
                )
            }
        }
        return result
    }

    override fun instances(from: LocalDate, to: LocalDate, hidden: Set<String>): List<EventInstance> {
        if (!hasPermission()) return emptyList()
        val zone = ZoneId.systemDefault()
        // Etwas Puffer, weil ganztägige Termine in UTC gespeichert sind.
        val begin = from.minusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
        val end = to.plusDays(2).atStartOfDay(zone).toInstant().toEpochMilli()
        val projection = arrayOf(
            Instances.EVENT_ID, Instances.TITLE, Instances.BEGIN, Instances.END, Instances.ALL_DAY,
            Instances.CALENDAR_ID, Instances.DISPLAY_COLOR, Instances.EVENT_LOCATION,
            Instances.STATUS, Instances.SELF_ATTENDEE_STATUS,
        )
        val result = mutableListOf<EventInstance>()
        Instances.query(cr, projection, begin, end)?.use { c ->
            while (c.moveToNext()) {
                val calendarId = c.getLong(5).toString()
                if (calendarId in hidden) continue
                if (!c.isNull(8) && c.getInt(8) == Events.STATUS_CANCELED) continue
                if (!c.isNull(9) && c.getInt(9) == CalendarContract.Attendees.ATTENDEE_STATUS_DECLINED) continue
                result += EventInstance(
                    eventId = c.getLong(0).toString(),
                    title = c.getString(1)?.takeIf { it.isNotBlank() } ?: "(ohne Titel)",
                    begin = c.getLong(2),
                    end = c.getLong(3),
                    allDay = c.getInt(4) == 1,
                    calendarId = calendarId,
                    color = c.getInt(6),
                    location = c.getString(7),
                )
            }
        }
        return result
    }

    override fun loadEvent(calendarId: String, eventId: String): EventDetails? {
        if (!hasPermission()) return null
        val id = eventId.toLongOrNull() ?: return null
        val projection = arrayOf(
            Events._ID, Events.CALENDAR_ID, Events.TITLE, Events.DESCRIPTION, Events.EVENT_LOCATION,
            Events.DTSTART, Events.DTEND, Events.ALL_DAY, Events.RRULE, Events.DURATION, Events.ORIGINAL_ID,
        )
        val details = cr.query(ContentUris.withAppendedId(Events.CONTENT_URI, id), projection, null, null, null)
            ?.use { c ->
                if (!c.moveToFirst()) return@use null
                val dtStart = c.getLong(5)
                val duration = Recurrence.parseAndroidDuration(c.getString(9))
                EventDetails(
                    id = c.getLong(0).toString(),
                    calendarId = c.getLong(1).toString(),
                    title = c.getString(2) ?: "",
                    description = c.getString(3) ?: "",
                    location = c.getString(4) ?: "",
                    dtStart = dtStart,
                    dtEnd = if (!c.isNull(6)) c.getLong(6) else duration?.let { dtStart + it },
                    allDay = c.getInt(7) == 1,
                    recurring = !c.getString(8).isNullOrBlank(),
                    reminderMinutes = null,
                    // Einzeln geänderte Wiederholung: eigene Zeile, wird wie ein einzelner Termin bearbeitet.
                    isException = !c.isNull(10),
                )
            } ?: return null
        val reminder = Reminders.query(cr, id, arrayOf(Reminders.MINUTES))?.use { c ->
            if (c.moveToFirst()) c.getInt(0) else null
        }
        return details.copy(reminderMinutes = reminder)
    }

    /** Titel, Ort und Beschreibung – gilt für alle Arten des Speicherns. */
    private fun textValues(form: EventForm) = ContentValues().apply {
        put(Events.TITLE, form.title.trim())
        put(Events.EVENT_LOCATION, form.location.trim())
        put(Events.DESCRIPTION, form.description.trim())
    }

    /** Beginn/Ende eines einzelnen Termins (oder einer einzeln geänderten Wiederholung). */
    private fun ContentValues.putSingleTimes(form: EventForm) {
        put(Events.ALL_DAY, if (form.allDay) 1 else 0)
        // Ganztägig: UTC-Mitternacht, Ende exklusiv (Tag nach dem letzten Tag).
        put(Events.EVENT_TIMEZONE, if (form.allDay) "UTC" else ZoneId.systemDefault().id)
        put(Events.DTSTART, form.startMillis())
        put(Events.DTEND, form.endMillis())
    }

    /** Beginn und Dauer einer Serie. Android verlangt bei Serien DURATION statt DTEND. */
    private fun ContentValues.putSeriesTimes(form: EventForm, start: Long) {
        put(Events.ALL_DAY, if (form.allDay) 1 else 0)
        put(Events.EVENT_TIMEZONE, if (form.allDay) "UTC" else ZoneId.systemDefault().id)
        put(Events.DTSTART, start)
        putNull(Events.DTEND)
        put(Events.DURATION, Recurrence.androidDuration(form.allDay, form.endMillis() - form.startMillis()))
    }

    private fun setReminder(eventId: Long, minutes: Int?) {
        cr.delete(Reminders.CONTENT_URI, "${Reminders.EVENT_ID}=?", arrayOf(eventId.toString()))
        minutes?.let {
            cr.insert(Reminders.CONTENT_URI, ContentValues().apply {
                put(Reminders.EVENT_ID, eventId)
                put(Reminders.MINUTES, it)
                put(Reminders.METHOD, Reminders.METHOD_ALERT)
            })
        }
    }

    private class Series(val dtStart: Long, val rrule: String, val allDay: Boolean)

    private fun loadSeries(id: Long): Series {
        val projection = arrayOf(Events.DTSTART, Events.RRULE, Events.ALL_DAY)
        return cr.query(ContentUris.withAppendedId(Events.CONTENT_URI, id), projection, null, null, null)?.use { c ->
            if (!c.moveToFirst() || c.getString(1).isNullOrBlank()) null
            else Series(c.getLong(0), c.getString(1), c.getInt(2) == 1)
        } ?: error("Serie nicht gefunden")
    }

    /** Wie viele Wiederholungen der Serie [id] vor [before] liegen (für Serien mit fester Anzahl). */
    private fun occurrencesBefore(id: Long, dtStart: Long, before: Long): Int {
        var n = 0
        Instances.query(cr, arrayOf(Instances.EVENT_ID, Instances.ORIGINAL_ID), dtStart, before - 1)?.use { c ->
            while (c.moveToNext()) {
                if (c.getLong(0) == id || (!c.isNull(1) && c.getLong(1) == id)) n++
            }
        }
        // Einzeln gelöschte Wiederholungen tauchen nicht als Vorkommen auf, zählen aber mit.
        cr.query(
            Events.CONTENT_URI, arrayOf(Events._ID),
            "${Events.ORIGINAL_ID}=? AND ${Events.STATUS}=? AND ${Events.ORIGINAL_INSTANCE_TIME}<?",
            arrayOf(id.toString(), Events.STATUS_CANCELED.toString(), before.toString()), null,
        )?.use { n += it.count }
        return n
    }

    /** Lässt die Serie vor [instanceStart] enden und entfernt einzeln geänderte spätere Wiederholungen. */
    private fun endSeriesBefore(id: Long, series: Series, instanceStart: Long) {
        cr.update(ContentUris.withAppendedId(Events.CONTENT_URI, id), ContentValues().apply {
            put(Events.RRULE, Recurrence.endBefore(series.rrule, instanceStart, series.allDay))
        }, null, null)
        cr.delete(
            Events.CONTENT_URI, "${Events.ORIGINAL_ID}=? AND ${Events.ORIGINAL_INSTANCE_TIME}>=?",
            arrayOf(id.toString(), instanceStart.toString()),
        )
    }

    override fun saveEvent(form: EventForm, scope: RecurrenceScope): String {
        val calendarId = requireNotNull(form.calendarId?.toLongOrNull()) { "Kein Kalender gewählt" }
        if (form.id == null) {
            val values = textValues(form).apply {
                putSingleTimes(form)
                put(Events.CALENDAR_ID, calendarId)
            }
            val uri = cr.insert(Events.CONTENT_URI, values) ?: error("Termin konnte nicht angelegt werden")
            return ContentUris.parseId(uri).also { setReminder(it, form.reminderMinutes) }.toString()
        }
        val id = form.id.toLong()
        val instanceStart = form.seriesInstanceStart
        if (!form.recurring || instanceStart == null) {
            cr.update(ContentUris.withAppendedId(Events.CONTENT_URI, id), textValues(form).apply { putSingleTimes(form) }, null, null)
            setReminder(id, form.reminderMinutes)
            return id.toString()
        }
        when (scope) {
            RecurrenceScope.THIS -> {
                // Ausnahme anlegen: Android kopiert die Serie und überschreibt die angegebenen Felder.
                val values = textValues(form).apply {
                    putSingleTimes(form)
                    put(Events.ORIGINAL_INSTANCE_TIME, instanceStart)
                }
                val uri = cr.insert(ContentUris.withAppendedId(Events.CONTENT_EXCEPTION_URI, id), values)
                    ?: error("Wiederholung konnte nicht geändert werden")
                return ContentUris.parseId(uri).also { setReminder(it, form.reminderMinutes) }.toString()
            }
            RecurrenceScope.FOLLOWING -> {
                val series = loadSeries(id)
                if (instanceStart <= series.dtStart) return saveEvent(form, RecurrenceScope.ALL)
                var rule = series.rrule
                Recurrence.count(rule)?.let { total ->
                    rule = Recurrence.withCount(rule, total - occurrencesBefore(id, series.dtStart, instanceStart))
                }
                rule = Recurrence.adaptUntil(rule, form.allDay, ZoneId.systemDefault())
                endSeriesBefore(id, series, instanceStart)
                val values = textValues(form).apply {
                    putSeriesTimes(form, form.startMillis())
                    put(Events.RRULE, rule)
                    put(Events.CALENDAR_ID, calendarId)
                }
                val uri = cr.insert(Events.CONTENT_URI, values) ?: error("Serie konnte nicht geteilt werden")
                return ContentUris.parseId(uri).also { setReminder(it, form.reminderMinutes) }.toString()
            }
            RecurrenceScope.ALL -> {
                val values = textValues(form)
                if (form.timesChanged()) {
                    val series = loadSeries(id)
                    values.putSeriesTimes(form, form.shiftedSeriesStart(series.dtStart))
                    if (form.allDay != series.allDay) {
                        values.put(Events.RRULE, Recurrence.adaptUntil(series.rrule, form.allDay, ZoneId.systemDefault()))
                    }
                }
                cr.update(ContentUris.withAppendedId(Events.CONTENT_URI, id), values, null, null)
                setReminder(id, form.reminderMinutes)
                return id.toString()
            }
        }
    }

    /** Löscht den Termin bzw. Wiederholungen davon. Android überträgt das Löschen zu Google. */
    override fun deleteEvent(form: EventForm, scope: RecurrenceScope) {
        val id = form.id?.toLongOrNull() ?: return
        val uri = ContentUris.withAppendedId(Events.CONTENT_URI, id)
        val instanceStart = form.seriesInstanceStart
        if (form.isException) {
            // Einzeln geänderte Wiederholung: absagen, sonst kehrt die ursprüngliche Wiederholung zurück.
            cr.update(uri, ContentValues().apply { put(Events.STATUS, Events.STATUS_CANCELED) }, null, null)
            return
        }
        if (!form.recurring || instanceStart == null) {
            cr.delete(uri, null, null)
            return
        }
        when (scope) {
            RecurrenceScope.THIS -> {
                val values = ContentValues().apply {
                    put(Events.ORIGINAL_INSTANCE_TIME, instanceStart)
                    put(Events.STATUS, Events.STATUS_CANCELED)
                }
                cr.insert(ContentUris.withAppendedId(Events.CONTENT_EXCEPTION_URI, id), values)
                    ?: error("Wiederholung konnte nicht gelöscht werden")
            }
            RecurrenceScope.FOLLOWING -> {
                val series = loadSeries(id)
                if (instanceStart <= series.dtStart) cr.delete(uri, null, null)
                else endSeriesBefore(id, series, instanceStart)
            }
            RecurrenceScope.ALL -> cr.delete(uri, null, null)
        }
    }

    /** Stößt sofort einen Abgleich aller Kalenderkonten mit dem Server an. */
    fun requestSync(): Int {
        val accounts = calendars()
            .filter { it.accountType != CalendarContract.ACCOUNT_TYPE_LOCAL }
            .map { Account(it.accountName, it.accountType) }
            .distinct()
        val extras = Bundle().apply {
            putBoolean(ContentResolver.SYNC_EXTRAS_MANUAL, true)
            putBoolean(ContentResolver.SYNC_EXTRAS_EXPEDITED, true)
        }
        accounts.forEach { ContentResolver.requestSync(it, CalendarContract.AUTHORITY, extras) }
        return accounts.size
    }
}
