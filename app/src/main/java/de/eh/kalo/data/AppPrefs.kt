package de.eh.kalo.data

import android.content.Context

object AppPrefs {
    private fun prefs(ctx: Context) = ctx.getSharedPreferences("kalender", Context.MODE_PRIVATE)

    // ---------------- Synchronisierungsart ----------------

    fun syncMode(ctx: Context): SyncMode =
        runCatching { SyncMode.valueOf(prefs(ctx).getString("sync_mode", null) ?: "") }.getOrDefault(SyncMode.DEVICE)

    fun setSyncMode(ctx: Context, mode: SyncMode) = prefs(ctx).edit().putString("sync_mode", mode.name).apply()

    /** Google-Konto (E-Mail), mit dem die direkte Anbindung angemeldet ist; null = nicht angemeldet. */
    fun googleAccount(ctx: Context): String? = prefs(ctx).getString("google_account", null)
    fun setGoogleAccount(ctx: Context, email: String?) = prefs(ctx).edit().putString("google_account", email).apply()

    /** Google verlangt eine erneute Anmeldung (Zugriff widerrufen oder abgelaufen). */
    fun googleAuthNeeded(ctx: Context): Boolean = prefs(ctx).getBoolean("google_auth_needed", false)
    fun setGoogleAuthNeeded(ctx: Context, needed: Boolean) =
        prefs(ctx).edit().putBoolean("google_auth_needed", needed).apply()

    fun lastGoogleSync(ctx: Context): Long = prefs(ctx).getLong("google_last_sync", 0L)
    fun setLastGoogleSync(ctx: Context, millis: Long) = prefs(ctx).edit().putLong("google_last_sync", millis).apply()

    // ---------------- Kalenderauswahl (je Synchronisierungsart getrennt) ----------------

    private fun suffix(ctx: Context) = if (syncMode(ctx) == SyncMode.GOOGLE_API) "_api" else ""

    /** Kalender, die der Nutzer ausgeblendet hat (gilt für App und Widget). */
    fun hiddenCalendars(ctx: Context): Set<String> =
        prefs(ctx).getStringSet("hidden_calendars${suffix(ctx)}", emptySet()).orEmpty().toSet()

    fun setHiddenCalendars(ctx: Context, ids: Set<String>) =
        prefs(ctx).edit().putStringSet("hidden_calendars${suffix(ctx)}", ids).apply()

    fun lastCalendarId(ctx: Context): String? = prefs(ctx).all["last_calendar${suffix(ctx)}"]?.toString()
    fun setLastCalendarId(ctx: Context, id: String) =
        prefs(ctx).edit().remove("last_calendar${suffix(ctx)}").putString("last_calendar${suffix(ctx)}", id).apply()

    // ---------------- Widget ----------------

    /** Deckkraft des Widget-Hintergrunds in Prozent (0 = durchsichtig, 100 = deckend); gilt für alle Widgets. */
    fun widgetOpacity(ctx: Context): Int = prefs(ctx).getInt("widget_opacity", 95).coerceIn(0, 100)
    fun setWidgetOpacity(ctx: Context, percent: Int) =
        prefs(ctx).edit().putInt("widget_opacity", percent.coerceIn(0, 100)).apply()

    /** Farbe des Terminbalkens im Widget (ARGB); 0 = wie die Schrift. */
    fun widgetBarColor(ctx: Context): Int = prefs(ctx).getInt("widget_bar_color", 0)
    fun setWidgetBarColor(ctx: Context, color: Int) = prefs(ctx).edit().putInt("widget_bar_color", color).apply()

    fun widgetMonthOffset(ctx: Context, widgetId: Int): Int = prefs(ctx).getInt("widget_offset_$widgetId", 0)
    fun setWidgetMonthOffset(ctx: Context, widgetId: Int, offset: Int) =
        prefs(ctx).edit().putInt("widget_offset_$widgetId", offset).apply()
    fun clearWidget(ctx: Context, widgetId: Int) = prefs(ctx).edit().remove("widget_offset_$widgetId").apply()
}
