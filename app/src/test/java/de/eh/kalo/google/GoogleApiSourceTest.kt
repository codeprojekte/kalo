package de.eh.kalo.google

import de.eh.kalo.data.EventForm
import de.eh.kalo.data.EventInstance
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId

/** Was die App an Google schickt, und wie der Zwischenspeicher nach dem Löschen aussieht. */
class GoogleApiSourceTest {
    private val berlin = ZoneId.of("Europe/Berlin")

    private fun form(allDay: Boolean, reminder: Int? = 30) = EventForm(
        calendarId = "ich@example.com",
        title = "  Weihnachtsfeier ",
        location = " Köln ",
        description = "",
        allDay = allDay,
        startDate = LocalDate.of(2026, 12, 18),
        startTime = LocalTime.of(19, 0),
        endDate = LocalDate.of(2026, 12, 19),
        endTime = LocalTime.of(1, 30),
        reminderMinutes = reminder,
    )

    @Test fun terminMitUhrzeit() {
        val body = GoogleApiSource.eventBody(form(allDay = false), berlin)
        assertEquals("Weihnachtsfeier", body.getString("summary"))
        assertEquals("Köln", body.getString("location"))
        val start = body.getJSONObject("start")
        assertEquals("2026-12-18T19:00:00+01:00", start.getString("dateTime"))
        assertEquals("Europe/Berlin", start.getString("timeZone"))
        // Kein "date": null – das lehnt Google bei neuen Terminen und Serien ab.
        assertFalse(start.has("date"))
        assertEquals("2026-12-19T01:30:00+01:00", body.getJSONObject("end").getString("dateTime"))
    }

    @Test fun sommerzeit() {
        val f = form(allDay = false).copy(startDate = LocalDate.of(2026, 7, 1), endDate = LocalDate.of(2026, 7, 1),
            endTime = LocalTime.of(20, 0))
        val body = GoogleApiSource.eventBody(f, berlin)
        assertEquals("2026-07-01T19:00:00+02:00", body.getJSONObject("start").getString("dateTime"))
    }

    @Test fun ganztaegigMitExklusivemEnde() {
        val body = GoogleApiSource.eventBody(form(allDay = true), berlin)
        val start = body.getJSONObject("start")
        val end = body.getJSONObject("end")
        assertEquals("2026-12-18", start.getString("date"))
        assertFalse(start.has("dateTime"))
        // letzter Tag ist der 19., Google erwartet den Tag danach
        assertEquals("2026-12-20", end.getString("date"))
        assertFalse(end.has("dateTime"))
    }

    @Test fun erinnerung() {
        val r = GoogleApiSource.eventBody(form(allDay = false, reminder = 15), berlin).getJSONObject("reminders")
        assertFalse(r.getBoolean("useDefault"))
        val o = r.getJSONArray("overrides")
        assertEquals(1, o.length())
        assertEquals("popup", o.getJSONObject(0).getString("method"))
        assertEquals(15, o.getJSONObject(0).getInt("minutes"))

        val none = GoogleApiSource.eventBody(form(allDay = false, reminder = null), berlin).getJSONObject("reminders")
        assertEquals(0, none.getJSONArray("overrides").length())
    }

    @Test fun bodyIstGueltigesJson() {
        val text = GoogleApiSource.eventBody(form(allDay = true), berlin).toString()
        assertEquals("Weihnachtsfeier", JSONObject(text).getString("summary"))
    }

    private fun ev(id: String, cal: String = "c") =
        EventInstance(id, id, 0, 0, allDay = true, calendarId = cal, color = 0, location = null)

    @Test fun loeschenEntferntSerieMitAllenWiederholungen() {
        val list = listOf(
            ev("serie"), ev("serie_20261204T100000Z"), ev("serie_20261211T100000Z"),
            ev("serie2_20261204"), // andere Serie, deren ID nur ähnlich beginnt
            ev("serie", cal = "anderer"), // gleiche ID in anderem Kalender
            ev("einzeln"),
        )
        val rest = GoogleApiSource.withoutEvent(list, "c", "serie")
        assertEquals(listOf("serie2_20261204", "serie", "einzeln"), rest.map { it.eventId })
        assertEquals("anderer", rest[1].calendarId)
    }

    @Test fun loeschenEinzeltermin() {
        val rest = GoogleApiSource.withoutEvent(listOf(ev("a"), ev("b")), "c", "a")
        assertEquals(listOf("b"), rest.map { it.eventId })
    }

    @Test fun wechselZuGanztaegigLeertDieUhrzeit() {
        val body = GoogleApiSource.eventBody(form(allDay = true), berlin, switchesType = true)
        val start = body.getJSONObject("start")
        assertEquals("2026-12-18", start.getString("date"))
        assertTrue(start.has("dateTime") && start.isNull("dateTime"))
    }

    @Test fun wechselZuUhrzeitLeertDasDatum() {
        val start = GoogleApiSource.eventBody(form(allDay = false), berlin, switchesType = true).getJSONObject("start")
        assertEquals("2026-12-18T19:00:00+01:00", start.getString("dateTime"))
        assertTrue(start.has("date") && start.isNull("date"))
    }

    @Test fun nurTextOhneZeiten() {
        val body = GoogleApiSource.eventBody(form(allDay = false), berlin, start = null)
        assertFalse(body.has("start"))
        assertFalse(body.has("end"))
        assertEquals("Weihnachtsfeier", body.getString("summary"))
    }

    @Test fun verschobenerBeginnBehaeltDauer() {
        // Serie "alle ändern": Beginn kommt von außen, die Dauer (6,5 h) aus dem Formular.
        val start = java.time.LocalDateTime.of(2026, 11, 6, 19, 0).atZone(berlin).toInstant().toEpochMilli()
        val body = GoogleApiSource.eventBody(form(allDay = false), berlin, start = start)
        assertEquals("2026-11-06T19:00:00+01:00", body.getJSONObject("start").getString("dateTime"))
        assertEquals("2026-11-07T01:30:00+01:00", body.getJSONObject("end").getString("dateTime"))
    }
}
