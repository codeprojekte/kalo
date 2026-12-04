package de.eh.kalo.widget

import android.app.job.JobParameters
import android.app.job.JobService

/** Läuft, wenn sich der Kalenderspeicher geändert hat, und zeichnet das Widget neu. */
class CalendarChangeJob : JobService() {
    override fun onStartJob(params: JobParameters): Boolean {
        WidgetRenderer.updateAll(this)
        // Inhalts-Trigger feuern nur einmal – für die nächste Änderung neu anmelden.
        WidgetScheduler.scheduleAll(this)
        return false
    }

    override fun onStopJob(params: JobParameters): Boolean = false
}
