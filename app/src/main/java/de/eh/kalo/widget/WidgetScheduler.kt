package de.eh.kalo.widget

import android.app.AlarmManager
import android.app.PendingIntent
import android.app.job.JobInfo
import android.app.job.JobScheduler
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.provider.CalendarContract
import de.eh.kalo.data.AppPrefs
import de.eh.kalo.data.SyncMode
import java.time.LocalDate
import java.time.ZoneId

/**
 * Hält das Widget aktuell:
 *  - ein Job, den Android startet, sobald sich Kalenderdaten ändern (z. B. nach einem Google-Sync),
 *  - ein Wecker kurz nach Mitternacht, damit "heute" weiterspringt.
 */
object WidgetScheduler {
    private const val JOB_ID = 4711

    fun hasWidgets(context: Context): Boolean =
        AppWidgetManager.getInstance(context)
            .getAppWidgetIds(ComponentName(context, MonthWidgetProvider::class.java)).isNotEmpty()

    fun scheduleAll(context: Context) {
        if (!hasWidgets(context)) return
        // Der Inhalts-Trigger lohnt nur bei Weg 2; bei Weg 1 zeichnet GoogleSync das Widget neu.
        if (AppPrefs.syncMode(context) == SyncMode.DEVICE) scheduleContentJob(context)
        else context.getSystemService(JobScheduler::class.java).cancel(JOB_ID)
        scheduleMidnight(context)
    }

    fun cancelAll(context: Context) {
        context.getSystemService(JobScheduler::class.java).cancel(JOB_ID)
        context.getSystemService(AlarmManager::class.java).cancel(midnightIntent(context))
    }

    fun scheduleContentJob(context: Context) {
        val info = JobInfo.Builder(JOB_ID, ComponentName(context, CalendarChangeJob::class.java))
            .addTriggerContentUri(
                JobInfo.TriggerContentUri(
                    CalendarContract.CONTENT_URI,
                    JobInfo.TriggerContentUri.FLAG_NOTIFY_FOR_DESCENDANTS,
                ),
            )
            .setTriggerContentUpdateDelay(1_000)
            .setTriggerContentMaxDelay(10_000)
            .build()
        context.getSystemService(JobScheduler::class.java).schedule(info)
    }

    private fun scheduleMidnight(context: Context) {
        val zone = ZoneId.systemDefault()
        val at = LocalDate.now(zone).plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli() + 5_000
        context.getSystemService(AlarmManager::class.java)
            .setAndAllowWhileIdle(AlarmManager.RTC, at, midnightIntent(context))
    }

    private fun midnightIntent(context: Context): PendingIntent =
        PendingIntent.getBroadcast(
            context, 1,
            Intent(context, MonthWidgetProvider::class.java).setAction(MonthWidgetProvider.ACTION_REFRESH),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
}
