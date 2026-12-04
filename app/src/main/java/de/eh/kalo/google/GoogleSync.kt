package de.eh.kalo.google

import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import de.eh.kalo.data.AppPrefs
import de.eh.kalo.data.EventInstance
import de.eh.kalo.data.SyncMode
import de.eh.kalo.widget.WidgetRenderer
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.time.LocalDate
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread

/**
 * Holt bei Weg 1 regelmäßig Kalender und Termine von Google in den [GoogleCache] – nach dem ersten
 * Mal nur noch die Änderungen.
 * Google kann Apps ohne eigenen Server nicht aktiv benachrichtigen – deshalb wird abgefragt:
 * beim Öffnen der App, per Sync-Knopf und im Hintergrund etwa alle 30 Minuten.
 */
object GoogleSync {
    private const val JOB_ID = 4712
    private val lock = Any()

    /** Zähler, der bei jeder Änderung des Zwischenspeichers steigt – die App lädt dann neu. */
    private val _changes = MutableStateFlow(0L)
    val changes: StateFlow<Long> = _changes

    fun notifyChanged(context: Context) {
        _changes.value = _changes.value + 1
        WidgetRenderer.updateAll(context)
    }

    /** Zeitfenster des Zwischenspeichers: 3 Monate zurück bis 15 Monate voraus. */
    fun window(today: LocalDate = LocalDate.now()): Pair<LocalDate, LocalDate> =
        today.minusMonths(3).withDayOfMonth(1) to today.plusMonths(15).withDayOfMonth(1).minusDays(1)

    /**
     * Abgleich (blockierend). Gibt die Zahl der Termine zurück.
     *
     * Je Kalender wird, wenn möglich, nur nach Änderungen seit dem letzten Abgleich gefragt
     * (Google-`syncToken`). Voll geladen wird ein Kalender, wenn es noch keinen Token gibt, der Token
     * abgelaufen ist (410 Gone), der Kalender neu ist bzw. seine Farbe geändert hat oder sich das
     * Zeitfenster (Monatswechsel) verschoben hat.
     */
    fun syncBlocking(context: Context): Int = synchronized(lock) {
        val api = GoogleCalendarApi(context)
        val (from, to) = window()
        val old = GoogleCache.get(context)
        val sameWindow = old != null && old.from == from && old.to == to
        val calendars = api.listCalendars()
        val events = mutableListOf<EventInstance>()
        val tokens = mutableMapOf<String, String>()

        for (cal in calendars) {
            var token = old?.syncTokens?.get(cal.id)
            val before = old?.calendars?.firstOrNull { it.id == cal.id }
            if (old != null && sameWindow && token != null && before != null && before.color == cal.color) {
                val changes = try {
                    api.listChanges(cal, token)
                } catch (e: GoogleCalendarApi.ApiError) {
                    if (e.code != 410) throw e
                    null // Token abgelaufen → unten voll laden
                }
                if (changes != null) {
                    val (list, newToken) = changes
                    events += GoogleChanges.apply(
                        events = old.events.filter { it.calendarId == cal.id },
                        calendarId = cal.id,
                        changes = list,
                        from = from,
                        to = to,
                        fetchSeries = { id -> api.listSeriesInstances(cal, id, from, to.plusDays(1)) },
                    )
                    newToken?.let { tokens[cal.id] = it }
                    continue
                }
                token = null
            }
            // Voller Abgleich dieses Kalenders. Den Token vorher holen: Was sich danach ändert,
            // kommt beim nächsten Mal (doppelt Gemeldetes schadet nicht).
            if (token == null) token = api.fetchSyncToken(cal)
            events += api.listInstances(cal, from, to.plusDays(1))
            token?.let { tokens[cal.id] = it }
        }

        val changed = old == null || old.calendars != calendars || old.events.toSet() != events.toSet()
        GoogleCache.put(context, GoogleCache.Snapshot(from, to, calendars, events, tokens))
        AppPrefs.setLastGoogleSync(context, System.currentTimeMillis())
        if (changed || !sameWindow) notifyChanged(context)
        events.size
    }

    fun schedulePeriodic(context: Context) {
        val info = JobInfo.Builder(JOB_ID, ComponentName(context, GoogleSyncJob::class.java))
            .setPeriodic(TimeUnit.MINUTES.toMillis(30), TimeUnit.MINUTES.toMillis(10))
            .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
            .setPersisted(true)
            .build()
        context.getSystemService(JobScheduler::class.java).schedule(info)
    }

    fun cancelPeriodic(context: Context) {
        context.getSystemService(JobScheduler::class.java).cancel(JOB_ID)
    }
}

/** Hintergrund-Abgleich für Weg 1. */
class GoogleSyncJob : JobService() {
    override fun onStartJob(params: JobParameters): Boolean {
        if (AppPrefs.syncMode(this) != SyncMode.GOOGLE_API || AppPrefs.googleAccount(this) == null) {
            GoogleSync.cancelPeriodic(this)
            return false
        }
        thread(name = "google-sync") {
            val retry = try {
                GoogleSync.syncBlocking(applicationContext)
                false
            } catch (_: GoogleCalendarApi.AuthRequired) {
                false // Nutzer muss in der App neu bestätigen – Hinweis erscheint dort.
            } catch (_: Exception) {
                true
            }
            jobFinished(params, retry)
        }
        return true
    }

    override fun onStopJob(params: JobParameters): Boolean = true
}
