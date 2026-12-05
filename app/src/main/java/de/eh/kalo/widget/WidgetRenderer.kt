package de.eh.kalo.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.view.View
import android.widget.RemoteViews
import de.eh.kalo.R
import de.eh.kalo.data.AppPrefs
import de.eh.kalo.data.CalendarSource
import de.eh.kalo.data.SyncMode
import de.eh.kalo.data.isoWeek
import de.eh.kalo.data.shortTitle
import de.eh.kalo.data.weeks
import de.eh.kalo.holidays.NrwHolidays
import de.eh.kalo.ui.MainActivity
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth

/** Baut die Monatsansicht des Widgets: links KW, Tage mit Terminen unterstrichen, Feiertage rot. */
object WidgetRenderer {
    private val rowIds = intArrayOf(R.id.row0, R.id.row1, R.id.row2, R.id.row3, R.id.row4, R.id.row5)

    fun updateAll(context: Context) {
        val mgr = AppWidgetManager.getInstance(context)
        val ids = mgr.getAppWidgetIds(ComponentName(context, MonthWidgetProvider::class.java))
        ids.forEach { update(context, mgr, it) }
    }

    fun update(context: Context, mgr: AppWidgetManager, widgetId: Int) {
        val pkg = context.packageName
        val today = LocalDate.now()
        val month = YearMonth.from(today).plusMonths(AppPrefs.widgetMonthOffset(context, widgetId).toLong())
        val weeks = month.weeks()

        // Nie übers Netz: bei Weg 1 liest das Widget nur den lokalen Zwischenspeicher.
        val source = CalendarSource.current(context, allowNetwork = false)
        val permitted = source.isReady()
        val eventDays: Set<LocalDate> = if (permitted) {
            runCatching {
                source.eventsByDay(weeks.first().first(), weeks.last().last(), AppPrefs.hiddenCalendars(context)).keys
            }.getOrDefault(emptySet())
        } else emptySet()

        val barColor = AppPrefs.widgetBarColor(context)

        val rv = RemoteViews(pkg, R.layout.widget_month)
        rv.setTextViewText(R.id.widget_title, month.shortTitle())
        rv.setInt(R.id.widget_bg, "setImageAlpha", AppPrefs.widgetOpacity(context) * 255 / 100)
        rv.setViewVisibility(R.id.widget_hint, if (permitted) View.GONE else View.VISIBLE)
        if (!permitted) {
            rv.setTextViewText(
                R.id.widget_hint,
                if (source.mode == SyncMode.GOOGLE_API) "Tippen, um dich bei Google anzumelden"
                else "Tippen, um den Kalenderzugriff zu erlauben",
            )
        }

        rv.setOnClickPendingIntent(R.id.btn_prev, actionIntent(context, widgetId, MonthWidgetProvider.ACTION_PREV))
        rv.setOnClickPendingIntent(R.id.btn_next, actionIntent(context, widgetId, MonthWidgetProvider.ACTION_NEXT))
        rv.setOnClickPendingIntent(R.id.btn_today, actionIntent(context, widgetId, MonthWidgetProvider.ACTION_TODAY))
        rv.setOnClickPendingIntent(R.id.btn_settings, settingsIntent(context))
        val openMonth = openMonthIntent(context, month)
        rv.setOnClickPendingIntent(R.id.widget_title, pickerIntent(context, widgetId))
        rv.setOnClickPendingIntent(R.id.title_area, openMonth)
        rv.setOnClickPendingIntent(R.id.widget_hint, openMonth)

        rowIds.forEachIndexed { index, rowId ->
            rv.removeAllViews(rowId)
            val week = weeks.getOrNull(index)
            if (week == null) {
                rv.setViewVisibility(rowId, View.GONE)
                return@forEachIndexed
            }
            rv.setViewVisibility(rowId, View.VISIBLE)

            val kw = RemoteViews(pkg, R.layout.widget_cell_week)
            kw.setTextViewText(R.id.cell, week.first().isoWeek().toString())
            rv.addView(rowId, kw)

            for (day in week) {
                val inMonth = YearMonth.from(day) == month
                // Rot sind nur gesetzliche Feiertage; Sonntage (auch Adventssonntage) nicht mehr.
                val red = NrwHolidays.isHoliday(day)
                val layout = when {
                    day == today -> R.layout.widget_cell_today
                    red && inMonth -> R.layout.widget_cell_day_red
                    red -> R.layout.widget_cell_day_red_other
                    inMonth -> R.layout.widget_cell_day
                    else -> R.layout.widget_cell_day_other
                }
                val cell = RemoteViews(pkg, layout)
                cell.setTextViewText(R.id.cell, day.dayOfMonth.toString())
                if (day.dayOfWeek == DayOfWeek.SATURDAY || day.dayOfWeek == DayOfWeek.SUNDAY) {
                    cell.setInt(R.id.cell_root, "setBackgroundResource", R.drawable.widget_weekend_bg)
                }
                if (day in eventDays) {
                    cell.setViewVisibility(R.id.bar, View.VISIBLE)
                    // Heute bleibt der Balken in der Schriftfarbe des Kreises, sonst wäre er evtl. unsichtbar.
                    if (barColor != 0 && day != today) cell.setInt(R.id.bar, "setBackgroundColor", barColor)
                }
                cell.setOnClickPendingIntent(R.id.cell_root, openAppIntent(context, day))
                rv.addView(rowId, cell)
            }
        }
        mgr.updateAppWidget(widgetId, rv)
    }

    /** Ändert nur die Hintergrund-Deckkraft aller Widgets – schnell genug für den Regler beim Ziehen. */
    fun updateOpacityAll(context: Context) {
        val mgr = AppWidgetManager.getInstance(context)
        val ids = mgr.getAppWidgetIds(ComponentName(context, MonthWidgetProvider::class.java))
        if (ids.isEmpty()) return
        val rv = RemoteViews(context.packageName, R.layout.widget_month)
        rv.setInt(R.id.widget_bg, "setImageAlpha", AppPrefs.widgetOpacity(context) * 255 / 100)
        mgr.partiallyUpdateAppWidget(ids, rv)
    }

    private fun pickerIntent(context: Context, widgetId: Int): PendingIntent {
        val intent = Intent(context, MonthPickerActivity::class.java)
            .setData(Uri.parse("kalo://picker/$widgetId")) // eigener PendingIntent je Widget
            .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widgetId)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
        return PendingIntent.getActivity(
            context, 2, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
    }

    private fun settingsIntent(context: Context): PendingIntent {
        val intent = Intent(context, WidgetSettingsActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
        return PendingIntent.getActivity(
            context, 1, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
    }

    private fun actionIntent(context: Context, widgetId: Int, action: String): PendingIntent {
        val intent = Intent(context, MonthWidgetProvider::class.java)
            .setAction(action)
            .setData(Uri.parse("kalo://widget/$widgetId/$action"))
            .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widgetId)
        return PendingIntent.getBroadcast(
            context, 0, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
    }

    private fun openMonthIntent(context: Context, month: YearMonth): PendingIntent {
        val intent = Intent(context, MainActivity::class.java)
            .setAction(MainActivity.ACTION_OPEN_DAY)
            .setData(Uri.parse("kalo://month/$month"))
            .putExtra(MainActivity.EXTRA_MONTH, month.toString())
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        return PendingIntent.getActivity(
            context, 0, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
    }

    fun openAppIntent(context: Context, day: LocalDate): PendingIntent {
        val intent = Intent(context, MainActivity::class.java)
            .setAction(MainActivity.ACTION_OPEN_DAY)
            .setData(Uri.parse("kalo://day/$day")) // eindeutige Daten je Tag → eigener PendingIntent
            .putExtra(MainActivity.EXTRA_DATE, day.toString())
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        return PendingIntent.getActivity(
            context, 0, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
    }
}
