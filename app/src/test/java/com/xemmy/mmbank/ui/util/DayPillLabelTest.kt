package com.xemmy.mmbank.ui.util

import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * dayPillLabel heads each day of the Activity feed: "Today"/"Yesterday" call out the two most
 * recent days, everything older just shows the date, with its year once that isn't this year.
 */
class DayPillLabelTest {

    private val today = LocalDate.of(2026, 7, 10)

    @Test
    fun `today reads Today with the date`() {
        assertEquals("Today · 10 Jul", dayPillLabel(today, today))
    }

    @Test
    fun `yesterday reads Yesterday with the date`() {
        assertEquals("Yesterday · 9 Jul", dayPillLabel(today.minusDays(1), today))
    }

    @Test
    fun `older days show only the date`() {
        assertEquals("3 Jul", dayPillLabel(today.minusDays(7), today))
    }

    @Test
    fun `a day of another year carries its year`() {
        val newYearToday = LocalDate.of(2026, 1, 1)
        assertEquals("Yesterday · 31 Dec 2025", dayPillLabel(LocalDate.of(2025, 12, 31), newYearToday))
        assertEquals("3 Jul 2025", dayPillLabel(LocalDate.of(2025, 7, 3), today))
    }

    @Test
    fun `toLocalDate truncates a timestamp to its calendar day`() {
        val zone = java.time.ZoneOffset.UTC
        val millis = LocalDate.of(2026, 7, 10).atTime(23, 45).toInstant(zone).toEpochMilli()
        assertEquals(LocalDate.of(2026, 7, 10), millis.toLocalDate(zone))
    }
}
