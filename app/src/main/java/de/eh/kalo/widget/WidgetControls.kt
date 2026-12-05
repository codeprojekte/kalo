package de.eh.kalo.widget

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.eh.kalo.data.AppPrefs

/** Auswahl für die Farbe des Terminbalkens; 0 = wie die Schrift. */
private val barColors: List<Pair<String, Int>> = listOf(
    "Wie Schrift" to 0,
    "Blau" to 0xFF1A73E8.toInt(),
    "Grün" to 0xFF188038.toInt(),
    "Orange" to 0xFFF29900.toInt(),
    "Rot" to 0xFFD93025.toInt(),
    "Lila" to 0xFF9334E6.toInt(),
    "Türkis" to 0xFF12B5CB.toInt(),
)

/**
 * Regler und Farbwahl fürs Widget, genutzt im Zahnrad-Fenster und in den App-Einstellungen.
 * Jede Änderung wird sofort gespeichert und an alle Widgets geschickt.
 */
@Composable
fun WidgetAppearanceControls(onOpacityChange: (Int) -> Unit = {}) {
    val context = LocalContext.current
    var opacity by remember { mutableIntStateOf(AppPrefs.widgetOpacity(context)) }
    var barColor by remember { mutableIntStateOf(AppPrefs.widgetBarColor(context)) }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text("Hintergrund-Deckkraft")
            Text("$opacity %", color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Slider(
            value = opacity.toFloat(),
            onValueChange = {
                val v = (it / 5f).toInt() * 5
                if (v != opacity) {
                    opacity = v
                    onOpacityChange(v)
                    AppPrefs.setWidgetOpacity(context, v)
                    WidgetRenderer.updateOpacityAll(context)
                }
            },
            valueRange = 0f..100f,
            steps = 19,
        )
        Text("Farbe des Terminbalkens")
        val auto = MaterialTheme.colorScheme.onSurface
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            barColors.forEach { (name, argb) ->
                val selected = argb == barColor
                Box(
                    Modifier
                        .size(36.dp)
                        .clip(CircleShape)
                        .background(if (argb == 0) auto else Color(argb))
                        .border(
                            if (selected) 3.dp else 0.dp,
                            if (selected) MaterialTheme.colorScheme.primary else Color.Transparent,
                            CircleShape,
                        )
                        .semantics { contentDescription = name; this.selected = selected }
                        .clickable {
                            barColor = argb
                            AppPrefs.setWidgetBarColor(context, argb)
                            WidgetRenderer.updateAll(context)
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    if (argb == 0) {
                        Text("A", color = MaterialTheme.colorScheme.surface, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                    } else if (selected) {
                        Box(Modifier.size(10.dp).background(Color.White, CircleShape))
                    }
                }
            }
        }
    }
}
