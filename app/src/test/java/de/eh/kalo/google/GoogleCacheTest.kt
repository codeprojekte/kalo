package de.eh.kalo.google

import de.eh.kalo.data.CalendarInfo
import de.eh.kalo.data.EventInstance
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class GoogleCacheTest {
    private val snapshot = GoogleCache.Snapshot(
        from = LocalDate.of(2026, 9, 1),
        to = LocalDate.of(2028, 2, 29),
        calendars = listOf(
            CalendarInfo("ich@example.com", "Privat", "ich@example.com", CalendarInfo.GOOGLE_ACCOUNT_TYPE,
                0xFF039BE5.toInt(), writable = true, isPrimary = true, defaultReminder = 30),
            CalendarInfo("de.german#holiday@group.v.calendar.google.com", "Feiertage", "ich@example.com",
                CalendarInfo.GOOGLE_ACCOUNT_TYPE, 0xFF0B8043.toInt(), writable = false, isPrimary = false),
        ),
        events = listOf(
            EventInstance("a", "Zahnarzt", 1_796_374_800_000, 1_796_380_200_000, allDay = false,
                calendarId = "ich@example.com", color = 0xFFD50000.toInt(), location = "Bonn",
                webLink = "https://calendar.google.com/a"),
            EventInstance("b_20261224", "Heiligabend", 1_798_070_400_000, 1_798_156_800_000, allDay = true,
                calendarId = "de.german#holiday@group.v.calendar.google.com", color = 0xFF0B8043.toInt(),
                location = null),
        ),
    )

    @Test fun speichernUndLadenErgibtDasGleiche() {
        val json = GoogleCache.encode(snapshot).toString()
        assertEquals(snapshot, GoogleCache.decode(JSONObject(json)))
    }

    @Test fun leererSnapshot() {
        val empty = snapshot.copy(calendars = emptyList(), events = emptyList())
        assertEquals(empty, GoogleCache.decode(JSONObject(GoogleCache.encode(empty).toString())))
    }

    @Test fun leererOrtWirdNull() {
        val ev = snapshot.events[0].copy(location = "", webLink = "")
        val back = GoogleCache.decode(JSONObject(GoogleCache.encode(snapshot.copy(events = listOf(ev))).toString()))
        assertEquals(null, back.events[0].location)
        assertEquals(null, back.events[0].webLink)
    }

    @Test fun zeitraumAbdeckung() {
        assertTrue(snapshot.covers(LocalDate.of(2026, 9, 1), LocalDate.of(2028, 2, 29)))
        assertTrue(snapshot.covers(LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 31)))
        assertFalse(snapshot.covers(LocalDate.of(2026, 8, 31), LocalDate.of(2026, 9, 30)))
        assertFalse(snapshot.covers(LocalDate.of(2028, 2, 1), LocalDate.of(2028, 3, 1)))
    }

    @Test fun zeitfensterDesAbgleichs() {
        // 3 Monate zurück (ab Monatsanfang) bis 15 Monate voraus (bis Monatsende)
        val (from, to) = GoogleSync.window(LocalDate.of(2026, 12, 4))
        assertEquals(LocalDate.of(2026, 9, 1), from)
        assertEquals(LocalDate.of(2028, 2, 29), to)
        // Monatsende: 31.5. minus 3 Monate ist der 28.2.
        val (f2, t2) = GoogleSync.window(LocalDate.of(2027, 5, 31))
        assertEquals(LocalDate.of(2027, 2, 1), f2)
        assertEquals(LocalDate.of(2028, 7, 31), t2)
    }
}
