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
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZoneOffset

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
            Events.DTSTART, Events.DTEND, Events.ALL_DAY, Events.RRULE,
        )
        val details = cr.query(ContentUris.withAppendedId(Events.CONTENT_URI, id), projection, null, null, null)
            ?.use { c ->
                if (!c.moveToFirst()) return@use null
                EventDetails(
                    id = c.getLong(0).toString(),
                    calendarId = c.getLong(1).toString(),
                    title = c.getString(2) ?: "",
                    description = c.getString(3) ?: "",
                    location = c.getString(4) ?: "",
                    dtStart = c.getLong(5),
                    dtEnd = if (c.isNull(6)) null else c.getLong(6),
                    allDay = c.getInt(7) == 1,
                    recurring = !c.getString(8).isNullOrBlank(),
                    reminderMinutes = null,
                )
            } ?: return null
        val reminder = Reminders.query(cr, id, arrayOf(Reminders.MINUTES))?.use { c ->
            if (c.moveToFirst()) c.getInt(0) else null
        }
        return details.copy(reminderMinutes = reminder)
    }

    override fun saveEvent(form: EventForm): String {
        val calendarId = requireNotNull(form.calendarId?.toLongOrNull()) { "Kein Kalender gewählt" }
        val values = ContentValues().apply {
            put(Events.TITLE, form.title.trim())
            put(Events.EVENT_LOCATION, form.location.trim())
            put(Events.DESCRIPTION, form.description.trim())
            if (form.allDay) {
                // Ganztägig: Beginn/Ende auf UTC-Mitternacht, Ende exklusiv (Tag nach dem letzten Tag).
                put(Events.ALL_DAY, 1)
                put(Events.EVENT_TIMEZONE, "UTC")
                put(Events.DTSTART, form.startDate.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli())
                put(Events.DTEND, form.endDate.plusDays(1).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli())
            } else {
                val zone = ZoneId.systemDefault()
                put(Events.ALL_DAY, 0)
                put(Events.EVENT_TIMEZONE, zone.id)
                put(Events.DTSTART, LocalDateTime.of(form.startDate, form.startTime).atZone(zone).toInstant().toEpochMilli())
                put(Events.DTEND, LocalDateTime.of(form.endDate, form.endTime).atZone(zone).toInstant().toEpochMilli())
            }
        }
        val id = if (form.id == null) {
            values.put(Events.CALENDAR_ID, calendarId)
            val uri = cr.insert(Events.CONTENT_URI, values) ?: error("Termin konnte nicht angelegt werden")
            ContentUris.parseId(uri)
        } else {
            val existing = form.id.toLong()
            cr.update(ContentUris.withAppendedId(Events.CONTENT_URI, existing), values, null, null)
            existing
        }
        cr.delete(Reminders.CONTENT_URI, "${Reminders.EVENT_ID}=?", arrayOf(id.toString()))
        form.reminderMinutes?.let { minutes ->
            cr.insert(Reminders.CONTENT_URI, ContentValues().apply {
                put(Reminders.EVENT_ID, id)
                put(Reminders.MINUTES, minutes)
                put(Reminders.METHOD, Reminders.METHOD_ALERT)
            })
        }
        return id.toString()
    }

    /** Löscht den Termin (bei Serien: die ganze Serie). Android überträgt das Löschen zu Google. */
    override fun deleteEvent(calendarId: String, eventId: String) {
        val id = eventId.toLongOrNull() ?: return
        cr.delete(ContentUris.withAppendedId(Events.CONTENT_URI, id), null, null)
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
