package com.gbetton.radiator.feature.radiators.autostop

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime

class EndTimesTest {
    private val paris = ZoneId.of("Europe/Paris")

    @Test
    fun `end times read and write as HH mm and invalid times are rejected`() {
        assertEquals(LocalTime.of(23, 0), parseEndTime("23:00"))
        assertEquals("07:05", LocalTime.of(7, 5).formatEndTime())
        listOf("25:00", "23:60", "9h", "", "23:00:00", "-1:00").forEach { assertNull(it, parseEndTime(it)) }
    }

    @Test
    fun `the default end time is 23 00`() {
        assertEquals(LocalTime.of(23, 0), DEFAULT_END_TIME)
    }

    @Test
    fun `the next stop is later today or tomorrow`() {
        val evening = ZonedDateTime.of(2026, 12, 1, 18, 30, 12, 0, paris)
        assertEquals(ZonedDateTime.of(2026, 12, 1, 23, 0, 0, 0, paris), nextStopAfter(LocalTime.of(23, 0), evening))

        val night = ZonedDateTime.of(2026, 12, 1, 23, 0, 0, 0, paris)
        assertEquals(ZonedDateTime.of(2026, 12, 2, 23, 0, 0, 0, paris), nextStopAfter(LocalTime.of(23, 0), night))

        assertEquals(ZonedDateTime.of(2026, 12, 2, 6, 15, 0, 0, paris), nextStopAfter(LocalTime.of(6, 15), evening))
    }

    @Test
    fun `the next stop keeps the wall clock time across a daylight saving change`() {
        // Paris moves from summer to winter time on the night of 25 October 2026.
        val beforeChange = ZonedDateTime.of(2026, 10, 25, 1, 0, 0, 0, paris)
        assertEquals(LocalTime.of(23, 0), nextStopAfter(LocalTime.of(23, 0), beforeChange).toLocalTime())
    }

    @Test
    fun `an end time must still be to come today`() {
        val now = ZonedDateTime.of(2026, 12, 1, 18, 30, 0, 0, paris)
        assertEquals(true, isUpcoming(LocalTime.of(23, 0), now))
        assertEquals(false, isUpcoming(LocalTime.of(18, 30), now))
        assertEquals(false, isUpcoming(LocalTime.of(7, 0), now))
    }

    @Test
    fun `turned on after its end time, a radiator gets 30 minutes from now rounded to the half hour`() {
        fun at(
            hour: Int,
            minute: Int,
        ) = ZonedDateTime.of(2026, 12, 1, hour, minute, 0, 0, paris)

        assertEquals(LocalTime.of(23, 30), endTimeSoonAfter(at(23, 12)))
        assertEquals(LocalTime.of(0, 0), endTimeSoonAfter(at(23, 30)))
        assertEquals(LocalTime.of(0, 0), endTimeSoonAfter(at(23, 15)))
        assertEquals(LocalTime.of(0, 30), endTimeSoonAfter(at(23, 50)))
    }
}
