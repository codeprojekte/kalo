package de.eh.kalo.google

import de.eh.kalo.data.CalendarInfo
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset

/** Umsetzung der Google-Antworten (JSON) in [de.eh.kalo.data.EventInstance]. */
class GoogleCalendarApiTest {
    private val calColor = 0xFF123456.toInt()
    private val cal = CalendarInfo(
        id = "ich@example.com", name = "Privat", accountName = "ich@example.com",
        accountType = CalendarInfo.GOOGLE_ACCOUNT_TYPE, color = calColor, writable = true, isPrimary = true,
    )

    private fun utcMidnight(y: Int, m: Int, d: Int) =
        LocalDate.of(y, m, d).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()

    @Test fun termineMitUhrzeit() {
        val ev = GoogleCalendarApi.parseInstance(cal, JSONObject("""
            {"id":"abc","summary":"Zahnarzt","location":"Bonn","htmlLink":"https://calendar.google.com/x",
             "start":{"dateTime":"2026-12-04T10:00:00+01:00","timeZone":"Europe/Berlin"},
             "end":{"dateTime":"2026-12-04T11:30:00+01:00"}}
        """))!!
        assertEquals("abc", ev.eventId)
        assertEquals("Zahnarzt", ev.title)
        assertFalse(ev.allDay)
        assertEquals(Instant.parse("2026-12-04T09:00:00Z").toEpochMilli(), ev.begin)
        assertEquals(Instant.parse("2026-12-04T10:30:00Z").toEpochMilli(), ev.end)
        assertEquals(cal.id, ev.calendarId)
        assertEquals(calColor, ev.color)
        assertEquals("Bonn", ev.location)
        assertEquals("https://calendar.google.com/x", ev.webLink)
    }

    @Test fun ganztaegigeTermineInUtcMitternacht() {
        val ev = GoogleCalendarApi.parseInstance(cal, JSONObject("""
            {"id":"u","summary":"Urlaub","start":{"date":"2026-12-28"},"end":{"date":"2027-01-02"}}
        """))!!
        assertTrue(ev.allDay)
        assertEquals(utcMidnight(2026, 12, 28), ev.begin)
        assertEquals(utcMidnight(2027, 1, 2), ev.end)
        assertEquals(5, ev.days().size)
        assertNull(ev.location)
        assertNull(ev.webLink)
    }

    @Test fun ohneTitelUndOhneEnde() {
        val ev = GoogleCalendarApi.parseInstance(cal, JSONObject("""
            {"id":"x","start":{"dateTime":"2026-12-04T10:00:00Z"}}
        """))!!
        assertEquals("(ohne Titel)", ev.title)
        assertEquals(ev.begin, ev.end)
    }

    @Test fun endeVorBeginnWirdKorrigiert() {
        val ev = GoogleCalendarApi.parseInstance(cal, JSONObject("""
            {"id":"x","start":{"dateTime":"2026-12-04T10:00:00Z"},"end":{"dateTime":"2026-12-04T09:00:00Z"}}
        """))!!
        assertEquals(ev.begin, ev.end)
    }

    @Test fun abgesagteUndAbgelehnteTermineFehlen() {
        assertNull(GoogleCalendarApi.parseInstance(cal, JSONObject("""
            {"id":"x","status":"cancelled","start":{"date":"2026-12-04"},"end":{"date":"2026-12-05"}}
        """)))
        assertNull(GoogleCalendarApi.parseInstance(cal, JSONObject("""
            {"id":"x","start":{"date":"2026-12-04"},"end":{"date":"2026-12-05"},
             "attendees":[{"email":"a@b.de","responseStatus":"accepted"},
                          {"email":"ich@example.com","self":true,"responseStatus":"declined"}]}
        """)))
        // Andere haben abgesagt, ich nicht → Termin bleibt
        val ok = GoogleCalendarApi.parseInstance(cal, JSONObject("""
            {"id":"x","start":{"date":"2026-12-04"},"end":{"date":"2026-12-05"},
             "attendees":[{"email":"a@b.de","responseStatus":"declined"},
                          {"email":"ich@example.com","self":true,"responseStatus":"accepted"}]}
        """))
        assertEquals("x", ok?.eventId)
    }

    @Test fun ohneBeginnKeinTermin() {
        assertNull(GoogleCalendarApi.parseInstance(cal, JSONObject("""{"id":"x","summary":"kaputt"}""")))
    }

    @Test fun terminfarbeUeberschreibtKalenderfarbe() {
        val ev = GoogleCalendarApi.parseInstance(cal, JSONObject("""
            {"id":"x","colorId":"11","start":{"date":"2026-12-04"},"end":{"date":"2026-12-05"}}
        """))!!
        assertEquals(0xFFD50000.toInt(), ev.color)
        // Unbekannte colorId → Kalenderfarbe
        val other = GoogleCalendarApi.parseInstance(cal, JSONObject("""
            {"id":"x","colorId":"99","start":{"date":"2026-12-04"},"end":{"date":"2026-12-05"}}
        """))!!
        assertEquals(calColor, other.color)
    }

    @Test fun farbenParsen() {
        val fb = 42
        assertEquals(0xFF039BE5.toInt(), GoogleCalendarApi.parseColor("#039BE5", fb))
        assertEquals(0xFF039BE5.toInt(), GoogleCalendarApi.parseColor("#039be5", fb))
        assertEquals(0x80FF0000.toInt(), GoogleCalendarApi.parseColor("#80FF0000", fb))
        assertEquals(fb, GoogleCalendarApi.parseColor(null, fb))
        assertEquals(fb, GoogleCalendarApi.parseColor("", fb))
        assertEquals(fb, GoogleCalendarApi.parseColor("039BE5", fb))
        assertEquals(fb, GoogleCalendarApi.parseColor("#12345", fb))
        assertEquals(fb, GoogleCalendarApi.parseColor("#GGGGGG", fb))
        assertEquals(fb, GoogleCalendarApi.parseColor("#-12345", fb))
    }

    @Test fun startUndEnde() {
        val e = JSONObject("""{"start":{"date":"2026-12-24"},"end":{"dateTime":"2026-12-24T18:00:00+01:00"}}""")
        assertEquals(utcMidnight(2026, 12, 24) to true, GoogleCalendarApi.startOf(e))
        assertEquals(Instant.parse("2026-12-24T17:00:00Z").toEpochMilli() to false, GoogleCalendarApi.endOf(e))
        assertNull(GoogleCalendarApi.startOf(JSONObject("{}")))
    }

    @Test fun fehlertextMitDetails() {
        val body = """{"error":{"code":400,"message":"Bad Request","errors":[{"domain":"global","reason":"invalid","message":"Invalid start time."}]}}"""
        assertEquals("Bad Request (invalid: Invalid start time.)", GoogleCalendarApi.errorMessage(body))
        val same = """{"error":{"code":400,"message":"Bad Request","errors":[{"reason":"badRequest","message":"Bad Request"}]}}"""
        assertEquals("Bad Request (badRequest)", GoogleCalendarApi.errorMessage(same))
        assertEquals("Not Found", GoogleCalendarApi.errorMessage("""{"error":{"message":"Not Found"}}"""))
        assertEquals(null, GoogleCalendarApi.errorMessage("kein JSON"))
    }
}
