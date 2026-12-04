package de.eh.kalo.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material.icons.filled.Today
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.eh.kalo.data.EventInstance
import de.eh.kalo.data.SyncMode
import de.eh.kalo.data.GERMAN
import de.eh.kalo.data.isoWeek
import de.eh.kalo.data.title
import de.eh.kalo.data.weeks
import de.eh.kalo.holidays.NrwHolidays
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.DateTimeFormatter

private val dayHeader = DateTimeFormatter.ofPattern("EEEE, d. MMMM yyyy", GERMAN)
private val timeFmt = DateTimeFormatter.ofPattern("HH:mm", GERMAN)
private val dateTimeFmt = DateTimeFormatter.ofPattern("d.M. HH:mm", GERMAN)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MonthScreen(vm: CalendarViewModel) {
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
                title = { Text(vm.month.title()) },
                navigationIcon = {
                    Row {
                        IconButton(onClick = { vm.shiftMonth(-1) }) { Icon(Icons.Filled.ChevronLeft, "Vorheriger Monat") }
                        IconButton(onClick = { vm.shiftMonth(1) }) { Icon(Icons.Filled.ChevronRight, "Nächster Monat") }
                    }
                },
                actions = {
                    IconButton(onClick = vm::goToday) { Icon(Icons.Filled.Today, "Heute") }
                    IconButton(onClick = vm::sync) { Icon(Icons.Filled.Sync, "Jetzt synchronisieren") }
                    IconButton(onClick = vm::openSettings) { Icon(Icons.Filled.Settings, "Einstellungen") }
                },
            )
        },
        floatingActionButton = {
            FloatingActionButton(onClick = vm::newEvent) { Icon(Icons.Filled.Add, "Neuer Termin") }
        },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { padding ->
        Column(Modifier.padding(padding).fillMaxSize()) {
            if (vm.busy) androidx.compose.material3.LinearProgressIndicator(Modifier.fillMaxWidth())
            if (vm.syncMode == SyncMode.GOOGLE_API && vm.googleAuthNeeded) {
                androidx.compose.material3.Card(
                    onClick = vm::connectGoogle,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp),
                    colors = androidx.compose.material3.CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.errorContainer,
                    ),
                ) {
                    Text(
                        "Google-Anmeldung abgelaufen – tippen, um sie zu erneuern",
                        modifier = Modifier.padding(12.dp),
                        color = MaterialTheme.colorScheme.onErrorContainer,
                    )
                }
            }
            MonthGrid(
                month = vm.month,
                today = vm.today,
                selected = vm.selected,
                eventsByDay = vm.eventsByDay,
                onSelect = vm::select,
                onSwipe = vm::shiftMonth,
            )
            HorizontalDivider()
            DayAgenda(
                date = vm.selected,
                events = vm.eventsByDay[vm.selected].orEmpty(),
                onOpen = vm::openEvent,
            )
        }
    }
}

@Composable
private fun MonthGrid(
    month: YearMonth,
    today: LocalDate,
    selected: LocalDate,
    eventsByDay: Map<LocalDate, List<EventInstance>>,
    onSelect: (LocalDate) -> Unit,
    onSwipe: (Int) -> Unit,
) {
    val red = redColor()
    val dim = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f)
    val weekColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f)

    Column(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp)
            .pointerInput(month) {
                var total = 0f
                detectHorizontalDragGestures(
                    onDragStart = { total = 0f },
                    onDragEnd = {
                        if (total > 120) onSwipe(-1) else if (total < -120) onSwipe(1)
                    },
                ) { _, dx -> total += dx }
            },
    ) {
        Row(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
            Text("KW", Modifier.width(36.dp), color = weekColor, fontSize = 12.sp, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
            listOf("Mo", "Di", "Mi", "Do", "Fr", "Sa", "So").forEachIndexed { i, d ->
                Text(
                    d, Modifier.weight(1f), fontSize = 12.sp,
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                    color = if (i == 6) red else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        for (week in month.weeks()) {
            Row(Modifier.fillMaxWidth().height(48.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    week.first().isoWeek().toString(), Modifier.width(36.dp), color = weekColor, fontSize = 12.sp,
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                )
                for (day in week) {
                    val inMonth = YearMonth.from(day) == month
                    val isRed = day.dayOfWeek == DayOfWeek.SUNDAY || NrwHolidays.isHoliday(day)
                    val hasEvents = !eventsByDay[day].isNullOrEmpty()
                    val isToday = day == today
                    val textColor = when {
                        isToday -> MaterialTheme.colorScheme.onPrimary
                        !inMonth -> if (isRed) red.copy(alpha = 0.45f) else dim
                        isRed -> red
                        else -> MaterialTheme.colorScheme.onSurface
                    }
                    Box(
                        Modifier.weight(1f).fillMaxHeight().clickable { onSelect(day) },
                        contentAlignment = Alignment.Center,
                    ) {
                        Box(
                            Modifier
                                .size(36.dp)
                                .clip(CircleShape)
                                .then(if (isToday) Modifier.background(MaterialTheme.colorScheme.primary) else Modifier)
                                .then(
                                    if (day == selected && !isToday)
                                        Modifier.border(2.dp, MaterialTheme.colorScheme.primary, CircleShape)
                                    else Modifier,
                                ),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                day.dayOfMonth.toString(),
                                color = textColor,
                                fontWeight = if (isToday || hasEvents) FontWeight.Bold else FontWeight.Normal,
                                textDecoration = if (hasEvents) TextDecoration.Underline else null,
                            )
                        }
                    }
                }
            }
        }
        Spacer(Modifier.height(4.dp))
    }
}

@Composable
private fun DayAgenda(date: LocalDate, events: List<EventInstance>, onOpen: (EventInstance) -> Unit) {
    val holiday = NrwHolidays.nameOf(date)
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 88.dp)) {
        item {
            Text(
                date.format(dayHeader).replaceFirstChar { it.uppercase() } + "  ·  KW ${date.isoWeek()}",
                style = MaterialTheme.typography.titleMedium,
            )
            Spacer(Modifier.height(8.dp))
        }
        if (holiday != null) {
            item {
                AgendaRow(color = redColor(), title = holiday, subtitle = "Feiertag in NRW", onClick = null)
            }
        }
        if (events.isEmpty() && holiday == null) {
            item {
                Text(
                    "Keine Termine",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(vertical = 8.dp),
                )
            }
        }
        items(events, key = { "${it.eventId}_${it.begin}" }) { ev ->
            AgendaRow(
                color = Color(ev.color),
                title = ev.title,
                subtitle = listOfNotNull(timeText(ev, date), ev.location?.takeIf { it.isNotBlank() }).joinToString("  ·  "),
                onClick = { onOpen(ev) },
            )
        }
    }
}

private fun timeText(ev: EventInstance, day: LocalDate): String {
    if (ev.allDay) {
        val days = ev.days()
        return if (days.size > 1) "ganztägig (Tag ${days.indexOf(day) + 1}/${days.size})" else "ganztägig"
    }
    val zone = ZoneId.systemDefault()
    val s = Instant.ofEpochMilli(ev.begin).atZone(zone)
    val e = Instant.ofEpochMilli(ev.end).atZone(zone)
    return if (s.toLocalDate() == e.toLocalDate()) "${s.format(timeFmt)} – ${e.format(timeFmt)}"
    else "${s.format(dateTimeFmt)} – ${e.format(dateTimeFmt)}"
}

@Composable
private fun AgendaRow(color: Color, title: String, subtitle: String, onClick: (() -> Unit)?) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(Modifier.width(4.dp).height(36.dp).clip(RoundedCornerShape(2.dp)).background(color))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (subtitle.isNotBlank()) {
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}
