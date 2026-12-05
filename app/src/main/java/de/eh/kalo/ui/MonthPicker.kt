package de.eh.kalo.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import java.time.YearMonth

private val monthNames = listOf("Jan", "Feb", "Mär", "Apr", "Mai", "Jun", "Jul", "Aug", "Sep", "Okt", "Nov", "Dez")

/**
 * Schnellauswahl eines Monats: oben das Jahr mit Pfeilen, darunter alle zwölf Monate.
 * Ein Tipp aufs Jahr zeigt eine Übersicht von zwölf Jahren, aus der man gezielt eins wählt.
 * Wird im Widget (eigenes Fenster) und in der App (Dialog) genutzt.
 */
@Composable
fun MonthPicker(current: YearMonth, onPick: (YearMonth) -> Unit) {
    val now = YearMonth.now()
    var year by remember { mutableIntStateOf(current.year) }
    var chooseYear by remember { mutableStateOf(false) }
    // Erstes Jahr der Jahresübersicht (Zwölferblock, der das gewählte Jahr enthält).
    var blockStart by remember { mutableIntStateOf(current.year - Math.floorMod(current.year, 12)) }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { if (chooseYear) blockStart -= 12 else year-- }) {
                Icon(Icons.Filled.ChevronLeft, if (chooseYear) "Frühere Jahre" else "Voriges Jahr")
            }
            Text(
                if (chooseYear) "$blockStart – ${blockStart + 11}" else year.toString(),
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(12.dp))
                    .clickable(enabled = !chooseYear) {
                        blockStart = year - Math.floorMod(year, 12)
                        chooseYear = true
                    }
                    .padding(vertical = 8.dp),
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
            )
            IconButton(onClick = { if (chooseYear) blockStart += 12 else year++ }) {
                Icon(Icons.Filled.ChevronRight, if (chooseYear) "Spätere Jahre" else "Nächstes Jahr")
            }
        }
        val labels = if (chooseYear) (0 until 12).map { (blockStart + it).toString() } else monthNames
        for (row in 0 until 4) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                for (col in 0 until 3) {
                    val i = row * 3 + col
                    val selected: Boolean
                    val isNow: Boolean
                    if (chooseYear) {
                        selected = blockStart + i == year
                        isNow = blockStart + i == now.year
                    } else {
                        selected = current == YearMonth.of(year, i + 1)
                        isNow = now == YearMonth.of(year, i + 1)
                    }
                    PickerCell(labels[i], selected, isNow, Modifier.weight(1f)) {
                        if (chooseYear) {
                            year = blockStart + i
                            chooseYear = false
                        } else {
                            onPick(YearMonth.of(year, i + 1))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PickerCell(label: String, selected: Boolean, isNow: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val shape = RoundedCornerShape(16.dp)
    val scheme = MaterialTheme.colorScheme
    Box(
        modifier
            .height(48.dp)
            .clip(shape)
            .background(if (selected) scheme.primary else scheme.surfaceContainerHighest)
            .then(if (isNow && !selected) Modifier.border(2.dp, scheme.primary, shape) else Modifier)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            label,
            color = if (selected) scheme.onPrimary else scheme.onSurface,
            fontWeight = if (selected || isNow) FontWeight.Bold else FontWeight.Normal,
        )
    }
}
