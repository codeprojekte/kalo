package de.eh.kalo.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.TextButton
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.selection.selectable
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.Slider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.LocalContext
import de.eh.kalo.data.AppPrefs
import de.eh.kalo.data.SyncMode
import de.eh.kalo.data.title
import de.eh.kalo.widget.WidgetRenderer
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(vm: CalendarViewModel) {
    val snackbar = androidx.compose.runtime.remember { androidx.compose.material3.SnackbarHostState() }
    androidx.compose.runtime.LaunchedEffect(vm.message) {
        vm.message?.let {
            snackbar.showSnackbar(it, withDismissAction = true, duration = androidx.compose.material3.SnackbarDuration.Long)
            vm.message = null
        }
    }
    Scaffold(
        snackbarHost = { androidx.compose.material3.SnackbarHost(snackbar) },
        topBar = {
            TopAppBar(
                title = { Text("Einstellungen") },
                navigationIcon = {
                    IconButton(onClick = vm::back) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Zurück") }
                },
            )
        },
    ) { padding ->
        val groups = vm.calendars.groupBy { it.accountName }
        LazyColumn(Modifier.padding(padding).fillMaxSize(), contentPadding = PaddingValues(16.dp)) {
            item { SyncSection(vm) }
            item {
                HorizontalDivider(Modifier.padding(vertical = 16.dp))
                WidgetSection()
            }
            item {
                HorizontalDivider(Modifier.padding(vertical = 16.dp))
                SectionTitle("Angezeigte Kalender")
            }
            if (vm.syncMode == SyncMode.DEVICE && !vm.hasPermission) {
                item {
                    Text(
                        "Für die Synchronisierung über das Android-Konto braucht die App Zugriff auf die " +
                            "Kalender dieses Geräts (Einstellungen → Apps → Kalo → Berechtigungen).",
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            } else if (vm.syncMode == SyncMode.GOOGLE_API && vm.calendars.isEmpty()) {
                item {
                    Text(
                        "Noch keine Kalender geladen – tippe oben auf „Jetzt abgleichen“.",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            } else if (vm.syncMode == SyncMode.DEVICE && vm.calendars.none { it.isGoogle }) {
                item {
                    Text(
                        "Kein Google-Kalender gefunden. Füge in den Android-Einstellungen unter " +
                            "„Passwörter & Konten“ dein Google-Konto hinzu und aktiviere dort die " +
                            "Kalender-Synchronisierung. Danach erscheinen deine Termine hier automatisch.",
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.padding(bottom = 16.dp),
                    )
                }
            }
            groups.forEach { (account, cals) ->
                item(key = "h_$account") {
                    Text(
                        account.ifBlank { "Lokal" },
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(top = 16.dp, bottom = 4.dp),
                    )
                }
                items(cals, key = { it.id }) { cal ->
                    Row(
                        Modifier.fillMaxWidth().clickable { vm.toggleCalendar(cal.id) }.padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Checkbox(checked = cal.id !in vm.hidden, onCheckedChange = { vm.toggleCalendar(cal.id) })
                        Box(Modifier.size(14.dp).background(Color(cal.color), CircleShape))
                        Column(Modifier.weight(1f)) {
                            Text(cal.name)
                            if (!cal.writable) {
                                Text("nur lesen", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
            }
            item {
                Text(
                    "Die Auswahl gilt für die App und das Widget.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 24.dp),
                )
            }
        }
    }
}

@Composable
private fun SectionTitle(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.titleMedium,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(bottom = 8.dp),
    )
}

private val syncTimeFmt = DateTimeFormatter.ofPattern("dd.MM. 'um' HH:mm")

@Composable
private fun SyncSection(vm: CalendarViewModel) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        SectionTitle("Synchronisierung mit Google")
        ModeOption(
            selected = vm.syncMode == SyncMode.DEVICE,
            enabled = !vm.busy,
            title = "Über das Android-Konto (Weg 2)",
            text = "Android gleicht die Kalender mit dem Google-Konto dieses Geräts ab. Keine eigene " +
                "Anmeldung nötig, Änderungen kommen meist innerhalb von Sekunden.",
            onClick = vm::useDeviceSync,
        )
        ModeOption(
            selected = vm.syncMode == SyncMode.GOOGLE_API,
            enabled = !vm.busy,
            title = "Direkt mit Google (Weg 1)",
            text = "Die App spricht selbst mit der Google-Kalender-API – nach einmaliger Anmeldung, " +
                "unabhängig vom Gerätekonto. Änderungen von außen kommen beim Öffnen der App und etwa " +
                "alle 30 Minuten im Hintergrund.",
            onClick = vm::useGoogleApiSync,
        )
        if (vm.busy) LinearProgressIndicator(Modifier.fillMaxWidth())

        val account = vm.googleAccount
        if (account != null) {
            Card(
                Modifier.fillMaxWidth(),
                colors = if (vm.googleAuthNeeded) {
                    CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer)
                } else CardDefaults.cardColors(),
            ) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("Google-Anmeldung", style = MaterialTheme.typography.titleSmall)
                    Text(account)
                    if (vm.lastGoogleSync > 0) {
                        val t = Instant.ofEpochMilli(vm.lastGoogleSync).atZone(ZoneId.systemDefault())
                        Text(
                            "Zuletzt abgeglichen: ${t.format(syncTimeFmt)}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    if (vm.googleAuthNeeded) {
                        Text("Google verlangt eine erneute Anmeldung.", color = MaterialTheme.colorScheme.error)
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (vm.googleAuthNeeded) {
                            OutlinedButton(onClick = vm::connectGoogle, enabled = !vm.busy) { Text("Erneut anmelden") }
                        } else if (vm.syncMode == SyncMode.GOOGLE_API) {
                            OutlinedButton(onClick = vm::sync, enabled = !vm.busy) { Text("Jetzt abgleichen") }
                        }
                        TextButton(onClick = vm::disconnectGoogle, enabled = !vm.busy) { Text("Abmelden") }
                    }
                }
            }
        }
    }
}

@Composable
private fun ModeOption(selected: Boolean, enabled: Boolean, title: String, text: String, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .selectable(selected = selected, enabled = enabled, role = Role.RadioButton, onClick = onClick)
            .padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        RadioButton(selected = selected, onClick = null, enabled = enabled)
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun WidgetSection() {
    val context = LocalContext.current
    var opacity by remember { mutableIntStateOf(AppPrefs.widgetOpacity(context)) }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        SectionTitle("Widget")
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text("Hintergrund-Deckkraft")
            Text("$opacity %", color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Slider(
            value = opacity.toFloat(),
            onValueChange = { opacity = (it / 5f).toInt() * 5 },
            onValueChangeFinished = {
                AppPrefs.setWidgetOpacity(context, opacity)
                WidgetRenderer.updateAll(context)
            },
            valueRange = 0f..100f,
            steps = 19,
        )
        // Vorschau: Widget-Hintergrund über einem bunten „Hintergrundbild“.
        val shape = RoundedCornerShape(20.dp)
        val base = if (isSystemInDarkTheme()) Color(0xFF202124) else Color.White
        Box(
            Modifier
                .fillMaxWidth()
                .height(64.dp)
                .background(Brush.linearGradient(listOf(Color(0xFF3F51B5), Color(0xFF00897B), Color(0xFFF9A825))), shape),
        ) {
            Box(
                Modifier
                    .padding(12.dp)
                    .fillMaxSize()
                    .background(base.copy(alpha = opacity / 100f), shape)
                    .border(1.dp, Color.White.copy(alpha = 0.2f), shape),
                contentAlignment = Alignment.Center,
            ) {
                Text(java.time.YearMonth.now().title(), color = if (isSystemInDarkTheme()) Color.White else Color(0xFF202124))
            }
        }
        Text(
            "Gilt für alle Kalo-Widgets auf dem Startbildschirm.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
