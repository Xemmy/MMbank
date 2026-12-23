package com.xemmy.mmbank.ui.screens.analytics

import org.junit.Assert.assertNull
import java.time.YearMonth
import java.time.LocalDate
import java.time.DayOfWeek
import org.junit.Assert.assertEquals
import org.junit.Test

class SpendingHeatmapTest {

    @Test
    fun `zero spend is always bucket zero`() {
        assertEquals(0, spendPercentileBucket(0.0, listOf(10.0, 20.0, 30.0)))
    }

    @Test
    fun `negative spend is treated as bucket zero`() {
        assertEquals(0, spendPercentileBucket(-5.0, listOf(10.0, 20.0)))
    }

    @Test
    fun `empty context with a positive amount is bucket zero`() {
        assertEquals(0, spendPercentileBucket(15.0, emptyList()))
    }

    @Test
    fun `all-zero context is bucket zero regardless of query`() {
        assertEquals(0, spendPercentileBucket(15.0, listOf(0.0, 0.0, 0.0)))
    }

    @Test
    fun `quartiles map to buckets 1 through 4`() {
        val amounts = listOf(10.0, 20.0, 30.0, 40.0)
        assertEquals(1, spendPercentileBucket(10.0, amounts))
        assertEquals(2, spendPercentileBucket(20.0, amounts))
        assertEquals(3, spendPercentileBucket(30.0, amounts))
        assertEquals(4, spendPercentileBucket(40.0, amounts))
    }

    @Test
    fun `zero-spend days in the context are excluded from the percentile calculation`() {
        val amounts = listOf(0.0, 0.0, 10.0, 20.0)
        // Only [10, 20] are ranked; 20 is the maximum, so it's bucket 4.
        assertEquals(4, spendPercentileBucket(20.0, amounts))
    }

    @Test
    fun `the lowest non-zero day still gets a visible bucket, not zero`() {
        val amounts = listOf(5.0, 50.0, 500.0)
        assertEquals(1, spendPercentileBucket(5.0, amounts))
    }

    @Test
    fun `tied amounts all rank at the top bucket`() {
        val amounts = listOf(10.0, 10.0, 10.0)
        assertEquals(4, spendPercentileBucket(10.0, amounts))
    }

    @Test
    fun `a value not present in the context is still ranked among it`() {
        val amounts = listOf(10.0, 20.0, 30.0, 40.0)
        // 25 ranks above 10 and 20 (2 of 4 <= 25) -> rank 0.5 -> bucket 2.
        assertEquals(2, spendPercentileBucket(25.0, amounts))
    }

    private fun days(from: String, count: Int): List<DailySpend> =
        (0L until count).map { DailySpend(LocalDate.parse(from).plusDays(it), it.toDouble()) }

    @Test
    fun `no days means no calendar`() {
        assertEquals(emptyList<CalendarPage>(), calendarPages(emptyList(), DayOfWeek.MONDAY))
    }

    @Test
    fun `a month is laid out in whole weeks from the first day of the week`() {
        // 1 December 2026 is a Tuesday.
        val page = calendarPages(days("2026-12-01", 31), DayOfWeek.MONDAY).single()
        assertEquals(YearMonth.of(2026, 12), page.month)
        assertEquals(5, page.weeks.size)
        page.weeks.forEach { assertEquals(7, it.size) }
        assertNull(page.weeks.first()[0])
        assertEquals(LocalDate.parse("2026-12-01"), page.weeks.first()[1]?.date)
        assertEquals(31, page.weeks.flatten().filterNotNull().size)
        val fromSunday = calendarPages(days("2026-12-01", 31), DayOfWeek.SUNDAY).single()
        assertEquals(LocalDate.parse("2026-12-01"), fromSunday.weeks.first()[2]?.date)
    }

    @Test
    fun `a short range over two months stays on one page`() {
        val page = calendarPages(days("2026-11-28", 7), DayOfWeek.MONDAY).single()
        assertNull(page.month)
        assertEquals(7, page.weeks.flatten().filterNotNull().size)
    }

    @Test
    fun `a long range gives one page a month, oldest first`() {
        val pages = calendarPages(days("2026-10-01", 92), DayOfWeek.MONDAY)
        assertEquals(listOf(10, 11, 12), pages.map { it.month?.monthValue })
        assertEquals(listOf(31, 30, 31), pages.map { it.weeks.flatten().filterNotNull().size })
    }
}
