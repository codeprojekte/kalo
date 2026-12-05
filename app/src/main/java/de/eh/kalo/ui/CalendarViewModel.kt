package de.eh.kalo.ui

import android.app.Application
import android.app.PendingIntent
import android.content.Intent
import android.database.ContentObserver
import android.os.Handler
import android.os.Looper
import android.provider.CalendarContract
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import de.eh.kalo.data.AppPrefs
import de.eh.kalo.data.CalendarInfo
import de.eh.kalo.data.CalendarRepository
import de.eh.kalo.data.CalendarSource
import de.eh.kalo.data.SyncMode
import de.eh.kalo.google.GoogleAuth
import de.eh.kalo.google.GoogleCache
import de.eh.kalo.google.GoogleCalendarApi
import de.eh.kalo.google.GoogleSync
import de.eh.kalo.data.EventForm
import de.eh.kalo.data.EventInstance
import de.eh.kalo.data.RecurrenceScope
import de.eh.kalo.data.weeks
import de.eh.kalo.widget.WidgetRenderer
import de.eh.kalo.widget.WidgetScheduler
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.YearMonth
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.temporal.ChronoUnit

sealed interface Screen {
    data object Month : Screen
    data object Edit : Screen
    data object Settings : Screen
}

class CalendarViewModel(app: Application) : AndroidViewModel(app) {
    private val device = CalendarRepository(app)
    private var source: CalendarSource = CalendarSource.current(app, allowNetwork = true)

    var syncMode by mutableStateOf(source.mode); private set
    /** Weg 2: Kalenderberechtigung erteilt. */
    var hasPermission by mutableStateOf(device.hasPermission()); private set
    /** Weg 1: angemeldetes Google-Konto. */
    var googleAccount by mutableStateOf(AppPrefs.googleAccount(app)); private set
    var googleAuthNeeded by mutableStateOf(AppPrefs.googleAuthNeeded(app)); private set
    var lastGoogleSync by mutableStateOf(AppPrefs.lastGoogleSync(app)); private set
    var busy by mutableStateOf(false); private set
    /** Von Google verlangte Bestätigung (Kontoauswahl, Zugriff erlauben); die Activity startet sie. */
    var authRequest by mutableStateOf<PendingIntent?>(null); private set
    var today by mutableStateOf(LocalDate.now()); private set
    var month by mutableStateOf(YearMonth.now()); private set
    var selected by mutableStateOf(LocalDate.now()); private set
    var eventsByDay by mutableStateOf<Map<LocalDate, List<EventInstance>>>(emptyMap()); private set
    var calendars by mutableStateOf<List<CalendarInfo>>(emptyList()); private set
    var hidden by mutableStateOf(AppPrefs.hiddenCalendars(app)); private set
    var screen by mutableStateOf<Screen>(Screen.Month); private set
    var form by mutableStateOf<EventForm?>(null); private set
    var message by mutableStateOf<String?>(null)

    val writableCalendars: List<CalendarInfo> get() = calendars.filter { it.writable }

    // Live-Aktualisierung: Ändert der Google-Sync etwas im Kalenderspeicher, laden wir neu.
    private val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
        override fun onChange(selfChange: Boolean) = scheduleReload()
    }
    private var observing = false
    private var reloadJob: Job? = null

    /** Darf die Monatsansicht gezeigt werden? Bei Weg 2 braucht es die Kalenderberechtigung. */
    val ready: Boolean get() = syncMode == SyncMode.GOOGLE_API || hasPermission

    init {
        if (hasPermission) startObserving()
        // Weg 1: Nach jedem Abgleich mit Google neu laden.
        viewModelScope.launch {
            GoogleSync.changes.collect {
                if (syncMode == SyncMode.GOOGLE_API) {
                    lastGoogleSync = AppPrefs.lastGoogleSync(app)
                    scheduleReload()
                }
            }
        }
        reload()
        if (syncMode == SyncMode.GOOGLE_API) syncGoogleIfStale()
    }

    private fun startObserving() {
        if (observing) return
        getApplication<Application>().contentResolver
            .registerContentObserver(CalendarContract.CONTENT_URI, true, observer)
        observing = true
    }

    override fun onCleared() {
        if (observing) getApplication<Application>().contentResolver.unregisterContentObserver(observer)
    }

    fun onPermissionResult() {
        hasPermission = device.hasPermission()
        if (hasPermission) {
            startObserving()
            reload()
            refreshWidgets()
        }
    }

    fun onResume() {
        val now = LocalDate.now()
        if (now != today) {
            if (selected == today) selected = now
            today = now
        }
        val granted = device.hasPermission()
        if (granted != hasPermission) onPermissionResult() else reload()
        if (syncMode == SyncMode.GOOGLE_API) syncGoogleIfStale()
    }

    private fun scheduleReload() {
        reloadJob?.cancel()
        reloadJob = viewModelScope.launch {
            delay(300)
            load()
        }
    }

    fun reload() {
        reloadJob?.cancel()
        reloadJob = viewModelScope.launch { load() }
    }

    private suspend fun load() {
        val src = source
        if (!src.isReady()) {
            calendars = emptyList()
            eventsByDay = emptyMap()
            return
        }
        val m = month
        val weeks = m.weeks()
        val h = hidden
        val result = withContext(Dispatchers.IO) {
            runCatching { src.calendars() to src.eventsByDay(weeks.first().first(), weeks.last().last(), h) }
        }
        if (src !== source) return // Synchronisierungsart wurde inzwischen gewechselt
        result.onSuccess { (cals, events) ->
            calendars = cals
            eventsByDay = events
        }.onFailure { handleError(it, "Laden fehlgeschlagen") }
    }

    private fun handleError(e: Throwable, prefix: String) {
        if (e is GoogleCalendarApi.AuthRequired) {
            googleAuthNeeded = true
            message = "Google verlangt eine erneute Anmeldung"
        } else {
            message = "$prefix: ${e.message}"
        }
    }

    // ---------------- Navigation im Monat ----------------

    fun shiftMonth(delta: Int) {
        month = month.plusMonths(delta.toLong())
        selected = if (month == YearMonth.from(today)) today else month.atDay(1)
        reload()
    }

    /** Sprung aus der Monatsauswahl. */
    fun goToMonth(target: YearMonth) {
        month = target
        selected = if (target == YearMonth.from(today)) today else target.atDay(1)
        reload()
    }

    /** Tagesübersicht (unteres Blatt) in der Monatsansicht offen. */
    var dayOpen by mutableStateOf(false)

    fun goToday() {
        month = YearMonth.from(today)
        selected = today
        reload()
    }

    fun select(date: LocalDate) {
        selected = date
        val ym = YearMonth.from(date)
        if (ym != month) {
            month = ym
            reload()
        }
    }

    /** Aufruf aus dem Widget: nur den Monat zeigen, keine Tagesübersicht. */
    fun openMonth(target: YearMonth) {
        screen = Screen.Month
        form = null
        dayOpen = false
        goToMonth(target)
    }

    /** Aufruf aus dem Widget: direkt zu einem Tag springen. */
    fun openDate(date: LocalDate) {
        screen = Screen.Month
        form = null
        select(date)
        dayOpen = true
    }

    fun sync() {
        if (syncMode == SyncMode.GOOGLE_API) {
            syncGoogle(silent = false)
            return
        }
        viewModelScope.launch {
            val n = withContext(Dispatchers.IO) { device.requestSync() }
            message = if (n == 0) "Kein Konto zum Synchronisieren gefunden" else "Synchronisierung angestoßen"
        }
    }

    private var googleSyncJob: Job? = null

    private fun syncGoogleIfStale() {
        if (System.currentTimeMillis() - AppPrefs.lastGoogleSync(getApplication()) > 5 * 60_000L) syncGoogle(silent = true)
    }

    private fun syncGoogle(silent: Boolean) {
        if (googleAccount == null || googleSyncJob?.isActive == true) return
        val app = getApplication<Application>()
        googleSyncJob = viewModelScope.launch {
            if (!silent) busy = true
            val result = withContext(Dispatchers.IO) { runCatching { GoogleSync.syncBlocking(app) } }
            busy = false
            result.onSuccess { n ->
                googleAuthNeeded = false
                lastGoogleSync = AppPrefs.lastGoogleSync(app)
                if (!silent) message = "Mit Google abgeglichen ($n Termine)"
            }.onFailure {
                if (it is GoogleCalendarApi.AuthRequired) googleAuthNeeded = true
                if (!silent || it is GoogleCalendarApi.AuthRequired) handleError(it, "Abgleich fehlgeschlagen")
            }
        }
    }

    // ---------------- Einstellungen: Synchronisierungsart ----------------

    fun openSettings() { screen = Screen.Settings }

    private fun applyMode(mode: SyncMode) {
        val app = getApplication<Application>()
        AppPrefs.setSyncMode(app, mode)
        syncMode = mode
        source = CalendarSource.current(app, allowNetwork = true)
        hidden = AppPrefs.hiddenCalendars(app)
        calendars = emptyList()
        eventsByDay = emptyMap()
        if (mode == SyncMode.GOOGLE_API) GoogleSync.schedulePeriodic(app) else GoogleSync.cancelPeriodic(app)
        reload()
        refreshWidgets()
    }

    /** Weg 2 wählen: Android-Konto. Die Google-Anmeldung bleibt bestehen, damit man zurückwechseln kann. */
    fun useDeviceSync() {
        if (syncMode == SyncMode.DEVICE) return
        applyMode(SyncMode.DEVICE)
        message = "Synchronisierung über das Android-Konto aktiv"
    }

    /** Weg 1 wählen: direkt mit Google. Meldet bei Bedarf an. */
    fun useGoogleApiSync() {
        if (googleAccount != null && !googleAuthNeeded) {
            if (syncMode != SyncMode.GOOGLE_API) applyMode(SyncMode.GOOGLE_API)
            syncGoogle(silent = false)
        } else {
            connectGoogle()
        }
    }

    /** Anmeldung bei Google starten (auch für "erneut anmelden"). */
    fun connectGoogle() {
        if (busy) return
        busy = true
        val app = getApplication<Application>()
        viewModelScope.launch {
            when (val o = withContext(Dispatchers.IO) { GoogleAuth.authorizeBlocking(app) }) {
                is GoogleAuth.Outcome.NeedsUser -> authRequest = o.intent // busy bleibt bis zum Ergebnis
                is GoogleAuth.Outcome.Token -> finishConnect(o.accessToken)
                is GoogleAuth.Outcome.Failed -> {
                    busy = false
                    message = o.message
                }
            }
        }
    }

    /** Die Activity hat die Bestätigung gestartet – Anfrage nicht noch einmal auslösen. */
    fun onAuthRequestLaunched() { authRequest = null }

    fun onAuthResult(data: Intent?) {
        when (val o = GoogleAuth.resultFromIntent(getApplication(), data)) {
            is GoogleAuth.Outcome.Token -> finishConnect(o.accessToken)
            is GoogleAuth.Outcome.NeedsUser -> authRequest = o.intent
            is GoogleAuth.Outcome.Failed -> {
                busy = false
                message = o.message
            }
        }
    }

    private fun finishConnect(token: String) {
        val app = getApplication<Application>()
        busy = true
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    // Das Hauptkalender-ID bei Google ist die E-Mail-Adresse des Kontos.
                    val cals = GoogleCalendarApi(app, token).listCalendars()
                    val email = cals.firstOrNull { it.isPrimary }?.id ?: "Google-Konto"
                    if (email != AppPrefs.googleAccount(app)) GoogleCache.clear(app)
                    AppPrefs.setGoogleAccount(app, email)
                    AppPrefs.setGoogleAuthNeeded(app, false)
                    email
                }
            }
            result.onSuccess { email ->
                googleAccount = email
                googleAuthNeeded = false
                applyMode(SyncMode.GOOGLE_API)
                busy = false
                syncGoogle(silent = false)
            }.onFailure {
                busy = false
                handleError(it, "Anmeldung fehlgeschlagen")
            }
        }
    }

    /** Abmelden: Zugriff bei Google widerrufen, Zwischenspeicher löschen, zurück zu Weg 2. */
    fun disconnectGoogle() {
        val app = getApplication<Application>()
        viewModelScope.launch {
            busy = true
            withContext(Dispatchers.IO) {
                GoogleAuth.revokeBlocking(app)
                GoogleCache.clear(app)
                AppPrefs.setGoogleAccount(app, null)
                AppPrefs.setGoogleAuthNeeded(app, false)
                AppPrefs.setLastGoogleSync(app, 0L)
            }
            googleAccount = null
            googleAuthNeeded = false
            lastGoogleSync = 0L
            busy = false
            applyMode(SyncMode.DEVICE)
            message = "Von Google abgemeldet"
        }
    }

    // ---------------- Kalenderauswahl ----------------

    fun toggleCalendar(id: String) {
        hidden = if (id in hidden) hidden - id else hidden + id
        AppPrefs.setHiddenCalendars(getApplication(), hidden)
        reload()
        refreshWidgets()
    }

    // ---------------- Termin anlegen / bearbeiten ----------------

    private fun defaultCalendarId(): String? {
        val writable = writableCalendars
        val last = AppPrefs.lastCalendarId(getApplication())
        return writable.firstOrNull { it.id == last }?.id
            ?: writable.firstOrNull { it.isGoogle && it.isPrimary }?.id
            ?: writable.firstOrNull { it.isGoogle }?.id
            ?: writable.firstOrNull()?.id
    }

    fun newEvent() {
        val now = LocalTime.now()
        val start = if (selected == today) now.truncatedTo(ChronoUnit.HOURS).plusHours(1) else LocalTime.of(9, 0)
        // Termin nach 23 Uhr würde über Mitternacht laufen → dann ganz einfach 23:00–23:59
        val startTime = if (start.hour == 0 && selected == today) LocalTime.of(23, 0) else start
        val endTime = if (startTime.hour == 23) LocalTime.of(23, 59) else startTime.plusHours(1)
        form = EventForm(
            calendarId = defaultCalendarId(),
            startDate = selected, startTime = startTime,
            endDate = selected, endTime = endTime,
        )
        screen = Screen.Edit
    }

    fun openEvent(instance: EventInstance) {
        viewModelScope.launch {
            val src = source
            val loaded = withContext(Dispatchers.IO) { runCatching { src.loadEvent(instance.calendarId, instance.eventId) } }
            val d = loaded.getOrElse {
                handleError(it, "Termin konnte nicht geladen werden")
                return@launch
            }
            if (d == null) {
                message = "Termin nicht gefunden"
                return@launch
            }
            val zone = ZoneId.systemDefault()
            // Für Serien zeigen wir die angetippte Wiederholung, sonst die gespeicherten Zeiten.
            val begin = if (d.recurring) instance.begin else d.dtStart
            val end = if (d.recurring) instance.end else (d.dtEnd ?: instance.end)
            val base = EventForm(
                id = d.id, calendarId = d.calendarId, title = d.title, location = d.location,
                description = d.description, allDay = d.allDay,
                startDate = selected, startTime = LocalTime.of(9, 0), endDate = selected, endTime = LocalTime.of(10, 0),
                reminderMinutes = d.reminderMinutes, recurring = d.recurring,
                webLink = d.webLink ?: instance.webLink, instanceId = d.instanceId,
                // Genauer Zeitpunkt der Wiederholung im Serienmuster (Weg 2: Beginn des Vorkommens).
                originalInstanceStart = if (d.recurring) d.originalInstanceStart ?: instance.begin else null,
                isException = d.isException,
            )
            val f = if (d.allDay) {
                val s = Instant.ofEpochMilli(begin).atZone(ZoneOffset.UTC).toLocalDate()
                val e = maxOf(s, Instant.ofEpochMilli(end).atZone(ZoneOffset.UTC).toLocalDate().minusDays(1))
                base.copy(startDate = s, endDate = e)
            } else {
                val s = LocalDateTime.ofInstant(Instant.ofEpochMilli(begin), zone)
                val e = LocalDateTime.ofInstant(Instant.ofEpochMilli(end), zone)
                base.copy(
                    startDate = s.toLocalDate(), startTime = s.toLocalTime().truncatedTo(ChronoUnit.MINUTES),
                    endDate = e.toLocalDate(), endTime = e.toLocalTime().truncatedTo(ChronoUnit.MINUTES),
                )
            }.let {
                // Bezugspunkt, um später geänderte Zeiten zu erkennen: so, wie das Formular sie zeigt.
                it.copy(instanceBegin = it.startMillis(zone), instanceEnd = it.endMillis(zone))
            }
            form = f
            screen = Screen.Edit
        }
    }

    fun updateForm(transform: (EventForm) -> EventForm) {
        form = form?.let(transform)
    }

    /** Beginn ändern und dabei die Dauer beibehalten. */
    fun setStart(date: LocalDate, time: LocalTime) {
        val f = form ?: return
        val oldStart = LocalDateTime.of(f.startDate, f.startTime)
        val oldEnd = LocalDateTime.of(f.endDate, f.endTime)
        val duration = java.time.Duration.between(oldStart, oldEnd).let { if (it.isNegative) java.time.Duration.ZERO else it }
        val newStart = LocalDateTime.of(date, time)
        val newEnd = newStart.plus(duration)
        form = f.copy(startDate = date, startTime = time, endDate = newEnd.toLocalDate(), endTime = newEnd.toLocalTime())
    }

    fun setEnd(date: LocalDate, time: LocalTime) {
        form = form?.copy(endDate = date, endTime = time)
    }

    fun saveForm(scope: RecurrenceScope = RecurrenceScope.ALL) {
        val f = form ?: return
        val problem = when {
            f.title.isBlank() -> "Bitte einen Titel eingeben"
            f.calendarId == null -> "Kein beschreibbarer Kalender vorhanden"
            f.allDay && f.endDate.isBefore(f.startDate) -> "Das Ende liegt vor dem Beginn"
            !f.allDay && LocalDateTime.of(f.endDate, f.endTime).isBefore(LocalDateTime.of(f.startDate, f.startTime)) ->
                "Das Ende liegt vor dem Beginn"
            else -> null
        }
        if (problem != null) {
            message = problem
            return
        }
        viewModelScope.launch {
            val src = source
            busy = true
            val result = withContext(Dispatchers.IO) { runCatching { src.saveEvent(f, scope) } }
            busy = false
            result.onSuccess {
                AppPrefs.setLastCalendarId(getApplication(), f.calendarId!!)
                message = if (f.id == null) "Termin angelegt" else "Termin gespeichert"
                closeEditor()
                select(f.startDate)
                reload()
                refreshWidgets()
            }.onFailure { handleError(it, "Speichern fehlgeschlagen") }
        }
    }

    fun deleteForm(scope: RecurrenceScope = RecurrenceScope.ALL) {
        val f = form ?: return
        if (f.id == null || f.calendarId == null) return
        viewModelScope.launch {
            val src = source
            busy = true
            val result = withContext(Dispatchers.IO) { runCatching { src.deleteEvent(f, scope) } }
            busy = false
            result.onFailure {
                handleError(it, "Löschen fehlgeschlagen")
                return@launch
            }
            message = when {
                !f.recurring -> "Termin gelöscht"
                scope == RecurrenceScope.THIS -> "Wiederholung gelöscht"
                scope == RecurrenceScope.FOLLOWING -> "Folgende Termine gelöscht"
                else -> "Serie gelöscht"
            }
            closeEditor()
            reload()
            refreshWidgets()
        }
    }

    fun closeEditor() {
        form = null
        screen = Screen.Month
    }

    fun back() {
        when (screen) {
            Screen.Edit -> closeEditor()
            Screen.Settings -> screen = Screen.Month
            Screen.Month -> Unit
        }
    }

    private fun refreshWidgets() {
        val app = getApplication<Application>()
        viewModelScope.launch(Dispatchers.IO) {
            WidgetRenderer.updateAll(app)
            WidgetScheduler.scheduleAll(app)
        }
    }
}
