package de.eh.kalo.widget

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import de.eh.kalo.ui.KaloTheme

/**
 * Kleines Einstellungsfenster, das vom Zahnrad im Widget geöffnet wird. Das Fenster ist durchsichtig und
 * sitzt unten, damit das Widget sichtbar bleibt; Änderungen am Regler wirken sofort auf alle Widgets.
 */
class WidgetSettingsActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            KaloTheme {
                // Tippen außerhalb der Karte schließt das Fenster.
                Box(
                    Modifier
                        .fillMaxSize()
                        .clickable(remember { MutableInteractionSource() }, indication = null) { finish() },
                    contentAlignment = Alignment.BottomCenter,
                ) {
                    Surface(
                        Modifier
                            .navigationBarsPadding()
                            .padding(12.dp)
                            .fillMaxWidth()
                            .clickable(remember { MutableInteractionSource() }, indication = null) {},
                        shape = RoundedCornerShape(24.dp),
                        tonalElevation = 3.dp,
                        shadowElevation = 8.dp,
                    ) {
                        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("Widget", style = MaterialTheme.typography.titleMedium)
                            WidgetAppearanceControls()
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                                TextButton(onClick = { finish() }) { Text("Fertig") }
                            }
                        }
                    }
                }
            }
        }
    }
}
