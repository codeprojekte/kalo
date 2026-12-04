package de.eh.kalo.widget

import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.content.Intent
import android.os.Bundle
import de.eh.kalo.data.AppPrefs
import de.eh.kalo.data.SyncMode
import de.eh.kalo.google.GoogleSync

class MonthWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(context: Context, mgr: AppWidgetManager, ids: IntArray) {
        ids.forEach { WidgetRenderer.update(context, mgr, it) }
        WidgetScheduler.scheduleAll(context)
        // Weg 1: sicherstellen, dass der Hintergrund-Abgleich mit Google läuft.
        if (AppPrefs.syncMode(context) == SyncMode.GOOGLE_API && AppPrefs.googleAccount(context) != null) {
            GoogleSync.schedulePeriodic(context)
        }
    }

    override fun onAppWidgetOptionsChanged(context: Context, mgr: AppWidgetManager, id: Int, options: Bundle) {
        WidgetRenderer.update(context, mgr, id)
    }

    override fun onEnabled(context: Context) = WidgetScheduler.scheduleAll(context)

    override fun onDisabled(context: Context) = WidgetScheduler.cancelAll(context)

    override fun onDeleted(context: Context, ids: IntArray) {
        ids.forEach { AppPrefs.clearWidget(context, it) }
    }

    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            ACTION_PREV, ACTION_NEXT, ACTION_TODAY -> {
                val id = intent.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID)
                if (id == AppWidgetManager.INVALID_APPWIDGET_ID) return
                val offset = when (intent.action) {
                    ACTION_PREV -> AppPrefs.widgetMonthOffset(context, id) - 1
                    ACTION_NEXT -> AppPrefs.widgetMonthOffset(context, id) + 1
                    else -> 0
                }
                AppPrefs.setWidgetMonthOffset(context, id, offset)
                WidgetRenderer.update(context, AppWidgetManager.getInstance(context), id)
            }
            ACTION_REFRESH,
            Intent.ACTION_TIME_CHANGED,
            Intent.ACTION_TIMEZONE_CHANGED,
            Intent.ACTION_LOCALE_CHANGED,
            Intent.ACTION_DATE_CHANGED -> {
                WidgetRenderer.updateAll(context)
                WidgetScheduler.scheduleAll(context)
            }
            else -> super.onReceive(context, intent)
        }
    }

    companion object {
        const val ACTION_PREV = "de.eh.kalo.widget.PREV"
        const val ACTION_NEXT = "de.eh.kalo.widget.NEXT"
        const val ACTION_TODAY = "de.eh.kalo.widget.TODAY"
        const val ACTION_REFRESH = "de.eh.kalo.widget.REFRESH"
    }
}
