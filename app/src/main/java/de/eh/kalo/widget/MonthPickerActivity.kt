package de.eh.kalo.widget

import android.appwidget.AppWidgetManager
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import de.eh.kalo.data.AppPrefs
import de.eh.kalo.ui.KaloTheme
import de.eh.kalo.ui.MonthPicker
import java.time.YearMonth
import java.time.temporal.ChronoUnit

/** Vom Monatsnamen im Widget geöffnet: Monat (und Jahr) direkt wählen. */
class MonthPickerActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val widgetId = intent.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID)
        if (widgetId == AppWidgetManager.INVALID_APPWIDGET_ID) {
            finish()
            return
        }
        val now = YearMonth.now()
        val current = now.plusMonths(AppPrefs.widgetMonthOffset(this, widgetId).toLong())
        setContent {
            KaloTheme {
                Box(
                    Modifier
                        .fillMaxSize()
                        .clickable(remember { MutableInteractionSource() }, indication = null) { finish() },
                    contentAlignment = Alignment.Center,
                ) {
                    Surface(
                        Modifier
                            .padding(24.dp)
                            .fillMaxWidth()
                            .clickable(remember { MutableInteractionSource() }, indication = null) {},
                        shape = RoundedCornerShape(28.dp),
                        tonalElevation = 3.dp,
                        shadowElevation = 8.dp,
                    ) {
                        Box(Modifier.padding(16.dp)) {
                            MonthPicker(current) { picked ->
                                val offset = ChronoUnit.MONTHS.between(now, picked).toInt()
                                AppPrefs.setWidgetMonthOffset(this@MonthPickerActivity, widgetId, offset)
                                WidgetRenderer.update(this@MonthPickerActivity, AppWidgetManager.getInstance(this@MonthPickerActivity), widgetId)
                                finish()
                            }
                        }
                    }
                }
            }
        }
    }
}
