package de.eh.kalo

import de.eh.kalo.data.EventInstance
import de.eh.kalo.google.GoogleChanges
import de.eh.kalo.google.GoogleChanges.Change
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneOffset

class GoogleChangesTest {
    private val from = LocalDate.of(2026, 9, 1)
    private val to = LocalDate.of(2028, 2, 29)
    private val zone = ZoneOffset.UTC

    private fun ev(id: String, day: LocalDate, cal: String = "a", title: String = id) = EventInstance(
        eventId = id, title = title,
        begin = day.atTime(10, 0).toInstant(ZoneOffset.UTC).toEpochMilli(),
        end = day.atTime(11, 0).toInstant(ZoneOffset.UTC).toEpochMilli(),
        allDay = false, calendarId = cal, color = 0, location = null,
    )

    private fun apply(
        events: List<EventInstance>,
        changes: List<Change>,
        series: Map<String, List<EventInstance>> = emptyMap(),
        fetched: MutableList<String> = mutableListOf(),
    ) = GoogleChanges.apply(events, "a", changes, from, to, { fetched += it; series[it].orEmpty() }, zone)

    private val day = LocalDate.of(2026, 12, 10)

    @Test
    fun keineAenderungenLassenAllesStehen() {
        val events = listOf(ev("x", day))
        assertEquals(events, apply(events, emptyList()))
    }

    @Test
    fun einzelterminWirdErsetztHinzugefuegtUndGeloescht() {
        val events = listOf(ev("x", day), ev("y", day), ev("x", day, cal = "b"))
        val result = apply(
            events,
            listOf(
                Change("x", instance = ev("x", day, title = "neu")),
                Change("y", cancelled = true),
                Change("z", instance = ev("z", day.plusDays(1))),
            ),
        )
        assertEquals(setOf("x/neu/a", "x/x/b", "z/z/a"), result.map { "${it.eventId}/${it.title}/${it.calendarId}" }.toSet())
    }

    @Test
    fun einzelterminAusserhalbDesFenstersFaelltRaus() {
        val result = apply(listOf(ev("x", day)), listOf(Change("x", instance = ev("x", LocalDate.of(2030, 1, 1)))))
        assertTrue(result.isEmpty())
    }

    @Test
    fun abgelehnterTerminOhneVorkommenFaelltRaus() {
        val result = apply(listOf(ev("x", day)), listOf(Change("x", instance = null)))
        assertTrue(result.isEmpty())
    }

    @Test
    fun geaenderteSerieWirdNeuGeholt() {
        val events = listOf(ev("s_20261201", day), ev("s_20261208", day), ev("sx", day))
        val fetched = mutableListOf<String>()
        val result = apply(
            events,
            listOf(Change("s", isSeriesMaster = true)),
            series = mapOf("s" to listOf(ev("s_20261202", day))),
            fetched = fetched,
        )
        assertEquals(listOf("s"), fetched)
        assertEquals(setOf("s_20261202", "sx"), result.map { it.eventId }.toSet())
    }

    @Test
    fun geaenderteAusnahmeHoltDieSerieNurEinmal() {
        val fetched = mutableListOf<String>()
        apply(
            listOf(ev("s_1", day)),
            listOf(Change("s_1", recurringEventId = "s", cancelled = true), Change("s_2", recurringEventId = "s")),
            fetched = fetched,
        )
        assertEquals(listOf("s"), fetched)
    }

    @Test
    fun geloeschteSerieEntferntAlleVorkommen() {
        val fetched = mutableListOf<String>()
        val result = apply(
            listOf(ev("s_1", day), ev("s_2", day), ev("t", day)),
            listOf(Change("s", isSeriesMaster = true, cancelled = true)),
            fetched = fetched,
        )
        assertTrue(fetched.isEmpty())
        assertEquals(listOf("t"), result.map { it.eventId })
    }
}
