package de.eh.kalo.ui

import android.Manifest
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import de.eh.kalo.data.SyncMode
import java.time.LocalDate

class MainActivity : ComponentActivity() {
    private val vm: CalendarViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (savedInstanceState == null) handleIntent(intent)
        setContent {
            KaloTheme {
                App(vm)
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIntent(intent)
    }

    override fun onResume() {
        super.onResume()
        vm.onResume()
    }

    private fun handleIntent(intent: Intent?) {
        val date = intent?.getStringExtra(EXTRA_DATE)?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
        val month = intent?.getStringExtra(EXTRA_MONTH)?.let { runCatching { java.time.YearMonth.parse(it) }.getOrNull() }
        when {
            date != null -> vm.openDate(date)
            month != null -> vm.openMonth(month)
        }
    }

    companion object {
        const val ACTION_OPEN_DAY = "de.eh.kalo.OPEN_DAY"
        const val EXTRA_DATE = "date"
        /** Nur den Monat zeigen, ohne einen Tag zu öffnen (freie Fläche neben dem Monat im Widget). */
        const val EXTRA_MONTH = "month"
    }
}

private val calendarPermissions = arrayOf(Manifest.permission.READ_CALENDAR, Manifest.permission.WRITE_CALENDAR)

@Composable
private fun App(vm: CalendarViewModel) {
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        vm.onPermissionResult()
    }
    LaunchedEffect(Unit) {
        if (vm.syncMode == SyncMode.DEVICE && !vm.hasPermission) launcher.launch(calendarPermissions)
    }

    // Weg 1: Google möchte, dass der Nutzer etwas bestätigt (Konto wählen, Kalenderzugriff erlauben).
    val authLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) {
        vm.onAuthResult(it.data)
    }
    val authRequest = vm.authRequest
    LaunchedEffect(authRequest) {
        if (authRequest != null) {
            vm.onAuthRequestLaunched()
            authLauncher.launch(IntentSenderRequest.Builder(authRequest).build())
        }
    }

    BackHandler(enabled = vm.screen != Screen.Month) { vm.back() }

    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        if (!vm.ready && vm.screen != Screen.Settings) {
            PermissionScreen(
                busy = vm.busy,
                onRequest = { launcher.launch(calendarPermissions) },
                onUseGoogle = vm::useGoogleApiSync,
                onSettings = vm::openSettings,
            )
        } else {
            when (vm.screen) {
                Screen.Month -> MonthScreen(vm)
                Screen.Edit -> EditScreen(vm)
                Screen.Settings -> SettingsScreen(vm)
            }
        }
    }
}

@Composable
private fun PermissionScreen(busy: Boolean, onRequest: () -> Unit, onUseGoogle: () -> Unit, onSettings: () -> Unit) {
    Column(
        Modifier.fillMaxSize().padding(32.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text("Kalenderzugriff benötigt", style = MaterialTheme.typography.headlineSmall)
        Text(
            "Die App zeigt die Termine deines Google-Kalenders an und trägt neue dort ein. " +
                "Dafür braucht sie Zugriff auf die Kalender dieses Geräts.",
            textAlign = TextAlign.Center,
        )
        Button(onClick = onRequest) { Text("Zugriff erlauben") }
        TextButton(onClick = onUseGoogle, enabled = !busy) { Text("Stattdessen direkt bei Google anmelden") }
        TextButton(onClick = onSettings) { Text("Einstellungen") }
        Text(
            "Falls die Abfrage nicht mehr erscheint: Einstellungen → Apps → Kalo → Berechtigungen.",
            style = MaterialTheme.typography.bodySmall,
            textAlign = TextAlign.Center,
        )
    }
}
