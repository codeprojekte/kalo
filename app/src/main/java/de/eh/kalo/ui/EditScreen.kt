package de.eh.kalo.ui

import android.content.ActivityNotFoundException
import android.content.ContentUris
import android.content.Intent
import android.provider.CalendarContract
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import de.eh.kalo.data.CalendarInfo
import de.eh.kalo.data.GERMAN
import de.eh.kalo.data.RecurrenceScope
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter

private val dateFmt = DateTimeFormatter.ofPattern("EE, d. MMM yyyy", GERMAN)
private val timeFmt = DateTimeFormatter.ofPattern("HH:mm", GERMAN)

private val reminderOptions: List<Pair<Int?, String>> = listOf(
    null to "Keine Erinnerung",
    0 to "Zum Terminbeginn",
    10 to "10 Minuten vorher",
    30 to "30 Minuten vorher",
    60 to "1 Stunde vorher",
    120 to "2 Stunden vorher",
    1440 to "1 Tag vorher",
    2880 to "2 Tage vorher",
)

private enum class Pick { START_DATE, START_TIME, END_DATE, END_TIME }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EditScreen(vm: CalendarViewModel) {
    val form = vm.form ?: return
    val series = form.recurring
    val context = LocalContext.current
    var pick by remember { mutableStateOf<Pick?>(null) }
    var confirmDelete by remember { mutableStateOf(false) }
    /** Bei Serien: Auswahl, welche Wiederholungen gespeichert werden. */
    var askSaveScope by remember { mutableStateOf(false) }
    val snackbar = remember { SnackbarHostState() }
    LaunchedEffect(vm.message) {
        vm.message?.let {
            snackbar.showSnackbar(it)
            vm.message = null
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        when {
                            form.id == null -> "Neuer Termin"
                            series -> "Serientermin bearbeiten"
                            else -> "Termin bearbeiten"
                        },
                    )
                },
                navigationIcon = {
                    IconButton(onClick = vm::closeEditor) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Zurück") }
                },
                actions = {
                    if (form.id != null) {
                        IconButton(onClick = { confirmDelete = true }) { Icon(Icons.Filled.Delete, "Löschen") }
                    }
                    TextButton(onClick = { if (series) askSaveScope = true else vm.saveForm() }) { Text("Speichern") }
                },
            )
        },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { padding ->
        Column(
            Modifier
                .padding(padding)
                .fillMaxSize()
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (series) {
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            "Das ist ein wiederkehrender Termin. Beim Speichern oder Löschen wählst du, ob es nur " +
                                "für diesen Termin, auch für die folgenden oder für alle gilt. Die Wiederholung " +
                                "selbst (z. B. wöchentlich) änderst du im Google Kalender.",
                        )
                        OutlinedButton(onClick = {
                            val link = form.webLink
                            val localId = form.id?.toLongOrNull()
                            val intent = when {
                                // Weg 1: Link von Google – öffnet die Google-Kalender-App oder den Browser.
                                link != null -> Intent(Intent.ACTION_VIEW, android.net.Uri.parse(link))
                                localId != null -> Intent(Intent.ACTION_VIEW, ContentUris.withAppendedId(CalendarContract.Events.CONTENT_URI, localId))
                                    .putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, form.instanceBegin ?: 0L)
                                    .putExtra(CalendarContract.EXTRA_EVENT_END_TIME, form.instanceEnd ?: 0L)
                                else -> return@OutlinedButton
                            }
                            try {
                                context.startActivity(intent)
                            } catch (_: ActivityNotFoundException) {
                                vm.message = "Keine Kalender-App zum Öffnen gefunden"
                            }
                        }) { Text("Im Google Kalender öffnen") }
                    }
                }
            }

            OutlinedTextField(
                value = form.title,
                onValueChange = { v -> vm.updateForm { it.copy(title = v) } },
                label = { Text("Titel") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )

            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("Ganztägig", Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
                Switch(
                    checked = form.allDay,
                    onCheckedChange = { v -> vm.updateForm { it.copy(allDay = v) } },
                )
            }

            DateTimeRow(
                label = "Beginn", date = form.startDate, time = form.startTime, showTime = !form.allDay,
                onDate = { pick = Pick.START_DATE }, onTime = { pick = Pick.START_TIME },
            )
            DateTimeRow(
                label = "Ende", date = form.endDate, time = form.endTime, showTime = !form.allDay,
                onDate = { pick = Pick.END_DATE }, onTime = { pick = Pick.END_TIME },
            )

            HorizontalDivider()

            CalendarPicker(
                calendars = vm.writableCalendars,
                selectedId = form.calendarId,
                // Ein bestehender Termin lässt sich nicht zuverlässig in einen anderen Kalender verschieben.
                enabled = form.id == null,
                onSelect = { id -> vm.updateForm { it.copy(calendarId = id) } },
            )

            OptionPicker(
                label = "Erinnerung",
                options = reminderOptions,
                selected = form.reminderMinutes,
                onSelect = { m -> vm.updateForm { it.copy(reminderMinutes = m) } },
            )

            OutlinedTextField(
                value = form.location,
                onValueChange = { v -> vm.updateForm { it.copy(location = v) } },
                label = { Text("Ort") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = form.description,
                onValueChange = { v -> vm.updateForm { it.copy(description = v) } },
                label = { Text("Beschreibung") },
                minLines = 3,
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.size(24.dp))
        }
    }

    when (pick) {
        Pick.START_DATE -> DatePick(form.startDate, { pick = null }) { vm.setStart(it, form.startTime) }
        Pick.END_DATE -> DatePick(form.endDate, { pick = null }) { vm.setEnd(it, form.endTime) }
        Pick.START_TIME -> TimePick(form.startTime, { pick = null }) { vm.setStart(form.startDate, it) }
        Pick.END_TIME -> TimePick(form.endTime, { pick = null }) { vm.setEnd(form.endDate, it) }
        null -> Unit
    }

    if (confirmDelete && series) {
        ScopeDialog(
            title = "Serientermin löschen",
            confirm = "Löschen",
            onDismiss = { confirmDelete = false },
            onConfirm = { scope -> confirmDelete = false; vm.deleteForm(scope) },
        )
    } else if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("Termin löschen?") },
            text = { Text("Der Termin wird auch im Google Kalender gelöscht.") },
            confirmButton = {
                TextButton(onClick = { confirmDelete = false; vm.deleteForm() }) { Text("Löschen") }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Abbrechen") } },
        )
    }

    if (askSaveScope) {
        ScopeDialog(
            title = "Serientermin speichern",
            confirm = "Speichern",
            onDismiss = { askSaveScope = false },
            onConfirm = { scope -> askSaveScope = false; vm.saveForm(scope) },
        )
    }
}

private val scopeOptions = listOf(
    RecurrenceScope.THIS to "Nur dieser Termin",
    RecurrenceScope.FOLLOWING to "Dieser und alle folgenden",
    RecurrenceScope.ALL to "Alle Termine der Serie",
)

/** Fragt wie der Google Kalender, welche Wiederholungen einer Serie betroffen sind. */
@Composable
private fun ScopeDialog(title: String, confirm: String, onDismiss: () -> Unit, onConfirm: (RecurrenceScope) -> Unit) {
    var choice by remember { mutableStateOf(RecurrenceScope.THIS) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(Modifier.selectableGroup()) {
                scopeOptions.forEach { (scope, label) ->
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .selectable(selected = choice == scope, role = Role.RadioButton) { choice = scope }
                            .padding(vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(selected = choice == scope, onClick = null)
                        Text(label, Modifier.padding(start = 12.dp), style = MaterialTheme.typography.bodyLarge)
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = { onConfirm(choice) }) { Text(confirm) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Abbrechen") } },
    )
}

@Composable
private fun DateTimeRow(
    label: String, date: LocalDate, time: LocalTime, showTime: Boolean,
    onDate: () -> Unit, onTime: () -> Unit,
) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.width(72.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
        TextButton(onClick = onDate, modifier = Modifier.weight(1f)) {
            Text(date.format(dateFmt), style = MaterialTheme.typography.bodyLarge)
        }
        if (showTime) {
            TextButton(onClick = onTime) {
                Text(time.format(timeFmt), style = MaterialTheme.typography.bodyLarge)
            }
        }
    }
}

@Composable
private fun CalendarPicker(calendars: List<CalendarInfo>, selectedId: String?, enabled: Boolean, onSelect: (String) -> Unit) {
    var open by remember { mutableStateOf(false) }
    val current = calendars.firstOrNull { it.id == selectedId }
    Box {
        Row(
            Modifier
                .fillMaxWidth()
                .clickable(enabled = enabled) { open = true }
                .padding(vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(Modifier.size(14.dp).background(current?.let { Color(it.color) } ?: Color.Gray, CircleShape))
            Column(Modifier.weight(1f)) {
                Text("Kalender", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(current?.name ?: "Kein Kalender gefunden", style = MaterialTheme.typography.bodyLarge)
                if (current != null) {
                    Text(current.accountName, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            calendars.forEach { cal ->
                DropdownMenuItem(
                    leadingIcon = { Box(Modifier.size(12.dp).background(Color(cal.color), CircleShape)) },
                    text = { Text("${cal.name}  (${cal.accountName})") },
                    onClick = { open = false; onSelect(cal.id) },
                )
            }
        }
    }
}

@Composable
private fun <T> OptionPicker(label: String, options: List<Pair<T, String>>, selected: T, onSelect: (T) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        Column(
            Modifier
                .fillMaxWidth()
                .clickable { open = true }
                .padding(vertical = 8.dp),
        ) {
            Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(options.firstOrNull { it.first == selected }?.second ?: "$selected Minuten vorher", style = MaterialTheme.typography.bodyLarge)
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            options.forEach { (value, text) ->
                DropdownMenuItem(text = { Text(text) }, onClick = { open = false; onSelect(value) })
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DatePick(initial: LocalDate, onDismiss: () -> Unit, onPick: (LocalDate) -> Unit) {
    val state = rememberDatePickerState(
        initialSelectedDateMillis = initial.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli(),
    )
    DatePickerDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(onClick = {
                state.selectedDateMillis?.let { onPick(Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate()) }
                onDismiss()
            }) { Text("OK") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Abbrechen") } },
    ) {
        DatePicker(state = state)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TimePick(initial: LocalTime, onDismiss: () -> Unit, onPick: (LocalTime) -> Unit) {
    val state = rememberTimePickerState(initialHour = initial.hour, initialMinute = initial.minute, is24Hour = true)
    AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(onClick = { onPick(LocalTime.of(state.hour, state.minute)); onDismiss() }) { Text("OK") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Abbrechen") } },
        text = { TimePicker(state = state) },
    )
}
