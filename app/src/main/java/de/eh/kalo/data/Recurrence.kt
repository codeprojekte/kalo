package de.eh.kalo.data

import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter

/** Welche Termine einer Serie eine Änderung oder ein Löschen betrifft. */
enum class RecurrenceScope {
    /** Nur die angetippte Wiederholung. */
    THIS,

    /** Die angetippte Wiederholung und alle späteren (die Serie wird geteilt). */
    FOLLOWING,

    /** Die ganze Serie. */
    ALL,
}

/**
 * Hilfen für Wiederholungsregeln (RRULE nach RFC 5545), wie sie Android und Google verwenden,
 * z. B. "FREQ=WEEKLY;BYDAY=MO;COUNT=10". Bei Google steht davor noch "RRULE:".
 */
object Recurrence {
    private val dateFmt = DateTimeFormatter.ofPattern("yyyyMMdd")
    private val utcFmt = DateTimeFormatter.ofPattern("yyyyMMdd'T'HHmmss'Z'").withZone(ZoneOffset.UTC)

    private const val PREFIX = "RRULE:"

    /** Zerlegt die Regel in ihre Teile (Reihenfolge bleibt erhalten, Schlüssel groß). */
    private fun parse(rule: String): Pair<String, LinkedHashMap<String, String>> {
        val prefix = if (rule.startsWith(PREFIX, ignoreCase = true)) rule.substring(0, PREFIX.length) else ""
        val parts = LinkedHashMap<String, String>()
        rule.substring(prefix.length).split(';').filter { it.isNotBlank() }.forEach { p ->
            val i = p.indexOf('=')
            if (i > 0) parts[p.substring(0, i).trim().uppercase()] = p.substring(i + 1).trim()
        }
        return prefix to parts
    }

    private fun format(prefix: String, parts: Map<String, String>) =
        prefix + parts.entries.joinToString(";") { "${it.key}=${it.value}" }

    /** true, wenn [line] eine RRULE ist (bei Google stehen auch EXDATE/RDATE in der Liste). */
    fun isRule(line: String) = line.startsWith(PREFIX, ignoreCase = true) || line.startsWith("FREQ=", ignoreCase = true)

    fun count(rule: String): Int? = parse(rule).second["COUNT"]?.toIntOrNull()

    /**
     * Beendet die Serie vor der Wiederholung, die am [instanceStart] (ms) beginnt: COUNT fällt weg,
     * UNTIL zeigt auf den letzten Zeitpunkt davor. Ganztägig als Datum, sonst als UTC-Zeitpunkt –
     * Google verlangt, dass UNTIL zum Typ des Serienbeginns passt.
     */
    fun endBefore(rule: String, instanceStart: Long, allDay: Boolean): String {
        val (prefix, parts) = parse(rule)
        parts.remove("COUNT")
        parts["UNTIL"] = if (allDay) {
            Instant.ofEpochMilli(instanceStart).atZone(ZoneOffset.UTC).toLocalDate().minusDays(1).format(dateFmt)
        } else {
            utcFmt.format(Instant.ofEpochMilli(instanceStart - 1000))
        }
        return format(prefix, parts)
    }

    /** Setzt COUNT auf [count] (für den abgetrennten Teil einer Serie mit fester Anzahl). */
    fun withCount(rule: String, count: Int): String {
        val (prefix, parts) = parse(rule)
        parts["COUNT"] = maxOf(1, count).toString()
        return format(prefix, parts)
    }

    /**
     * Passt ein vorhandenes UNTIL an, wenn die Serie zwischen ganztägig und mit Uhrzeit wechselt:
     * ganztägig → Datum, sonst → Ende jenes Tages in [zone], als UTC-Zeitpunkt.
     */
    fun adaptUntil(rule: String, allDay: Boolean, zone: ZoneId): String {
        val (prefix, parts) = parse(rule)
        val until = parts["UNTIL"] ?: return rule
        val isDate = !until.contains('T')
        if (allDay == isDate) return rule
        parts["UNTIL"] = if (allDay) {
            val instant = runCatching { Instant.from(utcFmt.parse(until)) }.getOrNull() ?: return rule
            instant.atZone(zone).toLocalDate().format(dateFmt)
        } else {
            val date = runCatching { LocalDate.parse(until, dateFmt) }.getOrNull() ?: return rule
            utcFmt.format(LocalDateTime.of(date, LocalTime.of(23, 59, 59)).atZone(zone).toInstant())
        }
        return format(prefix, parts)
    }

    /**
     * Neuer Serienbeginn bei "alle Termine": die Serie wandert um dieselbe Zeitspanne, um die der
     * Nutzer die angetippte Wiederholung verschoben hat (Wandzeit, damit Sommerzeit nichts verrückt).
     */
    fun shiftedStart(seriesStart: LocalDateTime, oldInstance: LocalDateTime, newInstance: LocalDateTime): LocalDateTime =
        seriesStart.plus(Duration.between(oldInstance, newInstance))

    /** Dauer im Format von Android (Events.DURATION) für Serientermine. */
    fun androidDuration(allDay: Boolean, millis: Long): String =
        if (allDay) "P${maxOf(1, Math.round(millis / 86_400_000.0))}D" else "P${maxOf(0, millis / 1000)}S"

    /** Liest Events.DURATION ("P3600S", "PT1H", "P1D", "P1W" …) in ms; unbekannt → null. */
    fun parseAndroidDuration(value: String?): Long? {
        if (value.isNullOrBlank()) return null
        val v = value.trim().uppercase().removePrefix("+")
        Regex("""P(\d+)W""").matchEntire(v)?.let { return it.groupValues[1].toLong() * 7 * 86_400_000 }
        val m = Regex("""P(?:(\d+)D)?(?:T?(?:(\d+)H)?(?:(\d+)M)?(?:(\d+)S)?)?""").matchEntire(v) ?: return null
        val (d, h, min, s) = m.destructured
        if (d.isEmpty() && h.isEmpty() && min.isEmpty() && s.isEmpty()) return null
        return ((d.toLongOrNull() ?: 0) * 86_400 + (h.toLongOrNull() ?: 0) * 3600 +
            (min.toLongOrNull() ?: 0) * 60 + (s.toLongOrNull() ?: 0)) * 1000
    }
}
