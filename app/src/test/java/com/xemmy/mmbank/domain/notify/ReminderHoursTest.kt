package com.xemmy.mmbank.domain.notify

import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ReminderHoursTest {

    private val dubai = ZoneId.of("Asia/Dubai")
    private fun at(day: Int, hour: Int, minute: Int = 0, zone: ZoneId = dubai) = ZonedDateTime.of(2026, 12, day, hour, minute, 0, 0, zone)

    @Test
    fun `the next run is the coming nine o'clock`() {
        assertEquals(at(24, 9), ReminderHours.nextRun(at(24, 3)))
        assertEquals(at(25, 9), ReminderHours.nextRun(at(24, 15, 30)))
        // Run right on time: tomorrow, not now again.
        assertEquals(at(25, 9), ReminderHours.nextRun(at(24, 9)))
        assertEquals(at(25, 9), ReminderHours.nextRun(at(24, 9, 1)))
    }

    @Test
    fun `it stays nine o'clock over a change of the clocks`() {
        val london = ZoneId.of("Europe/London")
        val next = ReminderHours.nextRun(ZonedDateTime.of(2026, 3, 28, 9, 0, 0, 0, london))
        assertEquals(LocalTime.of(9, 0), next.toLocalTime())
        assertEquals(29, next.dayOfMonth)
    }

    @Test
    fun `nothing is said between nine in the evening and eight in the morning`() {
        for (hour in listOf(21, 23, 0, 3, 7)) assertTrue("$hour:00", ReminderHours.isQuiet(LocalTime.of(hour, 0)))
        assertTrue(ReminderHours.isQuiet(LocalTime.of(7, 59)))
        for (hour in listOf(8, 9, 12, 20)) assertFalse("$hour:00", ReminderHours.isQuiet(LocalTime.of(hour, 0)))
        assertFalse(ReminderHours.isQuiet(ReminderHours.SEND_AT))
    }
}
