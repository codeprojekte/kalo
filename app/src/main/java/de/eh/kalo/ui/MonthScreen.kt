package de.eh.kalo.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.window.Dialog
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
    var pickerOpen by remember { mutableStateOf(false) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    // Tipp auf den Monat öffnet die Schnellauswahl für Monat und Jahr.
                    Row(
                        Modifier.clip(RoundedCornerShape(8.dp)).clickable { pickerOpen = true }.padding(horizontal = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(vm.month.title(), maxLines = 1, fontSize = 20.sp)
                        Icon(Icons.Filled.ArrowDropDown, "Monat wählen")
                    }
                },
                actions = {
                    IconButton(onClick = { vm.shiftMonth(-1) }, modifier = Modifier.size(40.dp)) { Icon(Icons.Filled.ChevronLeft, "Vorheriger Monat") }
                    IconButton(onClick = { vm.shiftMonth(1) }, modifier = Modifier.size(40.dp)) { Icon(Icons.Filled.ChevronRight, "Nächster Monat") }
                    IconButton(onClick = vm::goToday, modifier = Modifier.size(40.dp)) { Icon(Icons.Filled.Today, "Heute") }
                    IconButton(onClick = vm::sync, modifier = Modifier.size(40.dp)) { Icon(Icons.Filled.Sync, "Jetzt synchronisieren") }
                    IconButton(onClick = vm::openSettings, modifier = Modifier.size(40.dp)) { Icon(Icons.Filled.Settings, "Einstellungen") }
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
                onSelect = { vm.select(it); vm.dayOpen = true },
                onSwipe = vm::shiftMonth,
                showSelection = vm.dayOpen,
                modifier = Modifier.weight(1f),
            )
        }
    }

    if (pickerOpen) {
        Dialog(onDismissRequest = { pickerOpen = false }) {
            Surface(shape = RoundedCornerShape(28.dp), tonalElevation = 3.dp) {
                Box(Modifier.padding(16.dp)) {
                    MonthPicker(vm.month) {
                        vm.goToMonth(it)
                        pickerOpen = false
                    }
                }
            }
        }
    }

    if (vm.dayOpen) {
        ModalBottomSheet(onDismissRequest = { vm.dayOpen = false }) {
            DayAgenda(
                date = vm.selected,
                events = vm.eventsByDay[vm.selected].orEmpty(),
                onOpen = vm::openEvent,
                onNew = vm::newEvent,
            )
        }
    }
}

private val chipHeight = 16.dp
private val cellNumberArea = 26.dp

// Tageszahl ohne zusätzlichen Zeilenabstand, damit sie im Heute-Kreis genau mittig sitzt.
private val dayNumberStyle = TextStyle(
    lineHeight = 13.sp,
    platformStyle = PlatformTextStyle(includeFontPadding = false),
    lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.Both),
)
private val chipGap = 2.dp

/** Monatsraster wie im Google Kalender: jede Zelle zeigt die Termine des Tages als kleine farbige Streifen. */
@Composable
private fun MonthGrid(
    month: YearMonth,
    today: LocalDate,
    selected: LocalDate,
    eventsByDay: Map<LocalDate, List<EventInstance>>,
    onSelect: (LocalDate) -> Unit,
    onSwipe: (Int) -> Unit,
    showSelection: Boolean,
    modifier: Modifier = Modifier,
) {
    val red = redColor()
    val scheme = MaterialTheme.colorScheme
    val weekend = red.copy(alpha = if (isSystemInDarkTheme()) 0.14f else 0.08f)
    val weeks = month.weeks()

    Column(
        modifier
            .fillMaxWidth()
            .padding(horizontal = 4.dp)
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
        Row(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
            Text(
                "KW", Modifier.width(28.dp), color = scheme.onSurfaceVariant, fontSize = 12.sp,
                fontWeight = FontWeight.Bold, textAlign = TextAlign.Center,
            )
            listOf("Mo", "Di", "Mi", "Do", "Fr", "Sa", "So").forEachIndexed { i, d ->
                Text(
                    d, Modifier.weight(1f), fontSize = 14.sp, fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center,
                    color = if (i >= 5) red else scheme.onSurfaceVariant,
                )
            }
        }
        // Zeilenhöhe: so viel, wie der Tag mit den meisten Einträgen braucht, plus Platz für einen
        // weiteren – dann sieht man, dass nichts abgeschnitten ist. Reicht der Bildschirm nicht, teilen
        // sich die Wochen die volle Höhe (überzählige Einträge zeigen dann „+n“).
        val maxChips = weeks.flatten().maxOf { day ->
            eventsByDay[day].orEmpty().size + (if (NrwHolidays.isHoliday(day)) 1 else 0)
        }
        val rowHeight = cellNumberArea + (chipHeight + chipGap) * (maxChips + 1) + 4.dp
        BoxWithConstraints(Modifier.fillMaxWidth().weight(1f)) {
            val fits = rowHeight * weeks.size <= maxHeight
            Column(Modifier.fillMaxSize()) {
        for (week in weeks) {
            Row(
                Modifier.fillMaxWidth()
                    .then(if (fits) Modifier.height(rowHeight) else Modifier.weight(1f))
                    .padding(vertical = 1.dp),
            ) {
                Box(
                    Modifier
                        .width(28.dp)
                        .fillMaxHeight()
                        .padding(horizontal = 2.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(scheme.surfaceContainerHighest),
                    contentAlignment = Alignment.TopCenter,
                ) {
                    Text(
                        week.first().isoWeek().toString(), Modifier.padding(top = 4.dp),
                        color = scheme.onSurfaceVariant, fontSize = 12.sp, fontWeight = FontWeight.Bold,
                    )
                }
                for (day in week) {
                    DayCell(
                        day = day,
                        inMonth = YearMonth.from(day) == month,
                        isToday = day == today,
                        isSelected = showSelection && day == selected,
                        isWeekend = day.dayOfWeek == DayOfWeek.SATURDAY || day.dayOfWeek == DayOfWeek.SUNDAY,
                        events = eventsByDay[day].orEmpty(),
                        weekendTint = weekend,
                        red = red,
                        onClick = { onSelect(day) },
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
            }
        }
    }
}

@Composable
private fun DayCell(
    day: LocalDate,
    inMonth: Boolean,
    isToday: Boolean,
    isSelected: Boolean,
    isWeekend: Boolean,
    events: List<EventInstance>,
    weekendTint: Color,
    red: Color,
    onClick: () -> Unit,
    modifier: Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    val holiday = NrwHolidays.nameOf(day)
    val shape = RoundedCornerShape(8.dp)
    // Gesetzliche Feiertage stehen als roter Streifen vor den Terminen.
    val chips: List<Pair<String, Color>> =
        listOfNotNull(holiday?.let { it to red }) + events.map { it.title.ifBlank { "(ohne Titel)" } to Color(it.color) }

    BoxWithConstraints(
        modifier
            .fillMaxHeight()
            .padding(horizontal = 1.dp)
            .clip(shape)
            .background(scheme.surfaceContainerLow)
            .then(if (isWeekend) Modifier.background(weekendTint) else Modifier)
            // Ausgewählter Tag ist nur markiert, solange seine Tagesübersicht offen ist.
            .then(if (isSelected && !isToday) Modifier.border(1.5.dp, scheme.primary, shape) else Modifier)
            .clickable(onClick = onClick)
            .alpha(if (inMonth) 1f else 0.45f),
    ) {
        val numberArea = cellNumberArea
        val room = ((maxHeight - numberArea) / (chipHeight + chipGap)).toInt().coerceAtLeast(0)
        val shown = if (chips.size > room) (room - 1).coerceAtLeast(0) else chips.size
        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
            Box(Modifier.height(numberArea), contentAlignment = Alignment.Center) {
                // 24 dp Kreis in der 26 dp hohen Zahlenzeile. Die Zeilenhöhe der Zahl wird auf die
                // Schriftgröße gekürzt (ohne Font-Padding), sonst rutscht sie im Kreis nach unten.
                Box(
                    Modifier
                        .size(24.dp)
                        .clip(CircleShape)
                        .then(if (isToday) Modifier.background(scheme.primary) else Modifier),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        day.dayOfMonth.toString(),
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        style = dayNumberStyle,
                        color = when {
                            isToday -> scheme.onPrimary
                            holiday != null -> red
                            else -> scheme.onSurface
                        },
                    )
                }
            }
            chips.take(shown).forEach { (title, color) -> EventChip(title, color) }
            if (shown < chips.size) {
                Text(
                    "+${chips.size - shown}",
                    fontSize = 10.sp,
                    lineHeight = 12.sp,
                    color = scheme.onSurfaceVariant,
                    modifier = Modifier.height(chipHeight),
                )
            }
        }
    }
}

@Composable
private fun EventChip(title: String, color: Color) {
    Box(
        Modifier
            .padding(start = 2.dp, end = 2.dp, bottom = chipGap)
            .fillMaxWidth()
            .height(chipHeight)
            .clip(RoundedCornerShape(3.dp))
            .background(color)
            .padding(horizontal = 2.dp),
        contentAlignment = Alignment.CenterStart,
    ) {
        Text(
            title,
            color = if (color.luminance() > 0.6f) Color.Black else Color.White,
            fontSize = 10.sp,
            lineHeight = 12.sp,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Clip,
        )
    }
}

@Composable
private fun DayAgenda(date: LocalDate, events: List<EventInstance>, onOpen: (EventInstance) -> Unit, onNew: () -> Unit) {
    val holiday = NrwHolidays.nameOf(date)
    LazyColumn(Modifier.fillMaxWidth(), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 0.dp, bottom = 32.dp)) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    date.format(dayHeader).replaceFirstChar { it.uppercase() } + "  ·  KW ${date.isoWeek()}",
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.weight(1f),
                )
                IconButton(onClick = onNew) { Icon(Icons.Filled.Add, "Neuer Termin an diesem Tag") }
            }
            Spacer(Modifier.height(8.dp))
        }
        if (holiday != null) {
            item {
                // Feiertag bewusst schlicht: eine kleine Zeile, damit die Termine im Vordergrund stehen.
                Row(
                    Modifier.padding(bottom = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Box(Modifier.size(6.dp).background(redColor(), CircleShape))
                    Text(
                        "$holiday · Feiertag",
                        style = MaterialTheme.typography.bodySmall,
                        color = redColor(),
                    )
                }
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
