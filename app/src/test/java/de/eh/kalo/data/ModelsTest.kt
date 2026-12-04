package de.eh.kalo.data

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZoneOffset

class ModelsTest {
    private val berlin = ZoneId.of("Europe/Berlin")

    private fun utcMidnight(d: LocalDate) = d.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
    private fun berlin(y: Int, m: Int, d: Int, h: Int, min: Int = 0) =
        LocalDateTime.of(y, m, d, h, min).atZone(berlin).toInstant().toEpochMilli()

    private fun event(begin: Long, end: Long, allDay: Boolean) = EventInstance(
        eventId = "e", title = "T", begin = begin, end = end, allDay = allDay,
        calendarId = "c", color = 0, location = null,
    )

    @Test fun ganztaegigEinTag() {
        val d = LocalDate.of(2026, 12, 24)
        val ev = event(utcMidnight(d), utcMidnight(d.plusDays(1)), allDay = true)
        // Zeitzone darf bei ganztägigen Terminen keine Rolle spielen
        assertEquals(listOf(d), ev.days(berlin))
        assertEquals(listOf(d), ev.days(ZoneId.of("America/Los_Angeles")))
    }

    @Test fun ganztaegigMehrereTageEndeExklusiv() {
        val ev = event(utcMidnight(LocalDate.of(2026, 12, 30)), utcMidnight(LocalDate.of(2027, 1, 2)), allDay = true)
        assertEquals(
            listOf(LocalDate.of(2026, 12, 30), LocalDate.of(2026, 12, 31), LocalDate.of(2027, 1, 1)),
            ev.days(berlin),
        )
    }

    @Test fun ganztaegigOhneEnde() {
        val d = LocalDate.of(2026, 5, 1)
        assertEquals(listOf(d), event(utcMidnight(d), utcMidnight(d), allDay = true).days(berlin))
    }

    @Test fun terminBisMitternachtZaehltNichtZumFolgetag() {
        val ev = event(berlin(2026, 12, 4, 22), berlin(2026, 12, 5, 0), allDay = false)
        assertEquals(listOf(LocalDate.of(2026, 12, 4)), ev.days(berlin))
    }

    @Test fun terminUeberMitternacht() {
        val ev = event(berlin(2026, 12, 4, 22), berlin(2026, 12, 5, 2), allDay = false)
        assertEquals(listOf(LocalDate.of(2026, 12, 4), LocalDate.of(2026, 12, 5)), ev.days(berlin))
    }

    @Test fun terminInOrtszeit() {
        // 00:30–01:00 in Berlin ist in UTC 23:30–24:00 am Vortag
        val ev = event(berlin(2026, 12, 5, 0, 30), berlin(2026, 12, 5, 1, 0), allDay = false)
        assertEquals(listOf(LocalDate.of(2026, 12, 5)), ev.days(berlin))
        assertEquals(listOf(LocalDate.of(2026, 12, 4)), ev.days(ZoneOffset.UTC))
    }

    @Test fun terminOhneDauer() {
        val t = berlin(2026, 12, 4, 10)
        assertEquals(listOf(LocalDate.of(2026, 12, 4)), event(t, t, allDay = false).days(berlin))
    }
}
