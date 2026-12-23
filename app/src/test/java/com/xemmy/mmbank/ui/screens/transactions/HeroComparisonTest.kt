package com.xemmy.mmbank.ui.screens.transactions

import com.xemmy.mmbank.domain.filter.DateRangeFilter
import com.xemmy.mmbank.domain.filter.DateWindow
import com.xemmy.mmbank.domain.filter.TransactionFilterEngine
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HeroComparisonTest {

    private val today = d("2026-12-23")

    private fun d(text: String) = LocalDate.parse(text)

    private fun period(range: DateRangeFilter, on: LocalDate = today): ComparisonPeriod? =
        comparisonPeriod(range, TransactionFilterEngine.resolveDateWindow(range, null, on), on)

    @Test
    fun `this month so far compares with the same days of last month`() {
        assertEquals(
            ComparisonPeriod(DateWindow(d("2026-11-01"), d("2026-11-23")), ComparedWith.SAME_DAYS_LAST_MONTH),
            period(DateRangeFilter.ThisMonth),
        )
    }

    @Test
    fun `a finished month compares with the whole month before`() {
        val october = ComparisonPeriod(DateWindow(d("2026-10-01"), d("2026-10-31")), ComparedWith.MONTH_BEFORE)
        assertEquals(october, period(DateRangeFilter.LastMonth))
        assertEquals(october, period(DateRangeFilter.Custom(d("2026-11-01"), d("2026-11-30"))))
    }

    @Test
    fun `year to date compares with the same days of last year`() {
        assertEquals(
            ComparisonPeriod(DateWindow(d("2025-01-01"), d("2025-12-23")), ComparedWith.SAME_DAYS_LAST_YEAR),
            period(DateRangeFilter.YearToDate),
        )
    }

    @Test
    fun `a rolling filter compares with the days just before it`() {
        val week = period(DateRangeFilter.Past7Days)!!
        assertEquals(ComparisonPeriod(DateWindow(d("2026-12-10"), d("2026-12-16")), ComparedWith.DAYS_BEFORE), week)
        assertEquals(7, week.days)
        assertEquals(
            ComparisonPeriod(DateWindow(d("2026-12-22"), d("2026-12-22")), ComparedWith.DAYS_BEFORE),
            period(DateRangeFilter.Today),
        )
    }

    @Test
    fun `a custom period still running compares only the days that have passed`() {
        val p = period(DateRangeFilter.Custom(d("2026-12-20"), d("2026-12-29")))!!
        assertEquals(ComparedWith.SAME_DAYS_BEFORE, p.with)
        assertEquals(DateWindow(d("2026-12-10"), d("2026-12-13")), p.window)
    }

    @Test
    fun `no time limit has nothing to compare with`() {
        assertNull(period(DateRangeFilter.All))
    }

    @Test
    fun `caption names what it compares with`() {
        fun of(days: Long, with: ComparedWith = ComparedWith.DAYS_BEFORE) =
            ComparisonPeriod(DateWindow(today.minusDays(days - 1), today), with)
        assertEquals("↑20% vs the 7 days before", heroComparisonCaption(120.0, 100.0, of(7)))
        assertEquals("↓50% vs the day before", heroComparisonCaption(50.0, 100.0, of(1)))
        assertEquals("≈ same as the 30 days before", heroComparisonCaption(100.2, 100.0, of(30)))
        assertEquals("↑20% vs the same days last month", heroComparisonCaption(120.0, 100.0, of(23, ComparedWith.SAME_DAYS_LAST_MONTH)))
        assertEquals("↓50% vs the month before", heroComparisonCaption(50.0, 100.0, of(31, ComparedWith.MONTH_BEFORE)))
        assertNull(heroComparisonCaption(100.0, null, of(7)))
        assertNull(heroComparisonCaption(100.0, 0.0, of(7)))
        assertNull(heroComparisonCaption(100.0, 50.0, null))
    }

    @Test
    fun `totals sit side by side only when whole amounts fit`() {
        // A usual phone (412dp less the card's margins) at normal and slightly larger text.
        assertTrue(heroFitsColumns(348f, 16f, 1.0f))
        assertTrue(heroFitsColumns(348f, 16f, 1.15f))
        // A small phone with large text lists them instead.
        assertFalse(heroFitsColumns(296f, 16f, 1.3f))
        assertFalse(heroFitsColumns(348f, 16f, 2.0f))
    }
}
