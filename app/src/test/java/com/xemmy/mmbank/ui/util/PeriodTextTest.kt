package com.xemmy.mmbank.ui.util

import com.xemmy.mmbank.domain.filter.PeriodUnit
import com.xemmy.mmbank.domain.filter.PeriodWindow
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Test

/** The name of the period on the Insights and Plan screens. */
class PeriodTextTest {
    private val today = LocalDate.of(2026, 3, 18) // Wednesday

    private fun label(window: PeriodWindow) = periodLabel(window, today)

    @Test
    fun `this and last are said in words, anything older by its date`() {
        assertEquals("This week", label(PeriodWindow.of(PeriodUnit.WEEK, today)))
        assertEquals("Last week", label(PeriodWindow.of(PeriodUnit.WEEK, today).previous()))
        assertEquals("2 Mar – 8 Mar", label(PeriodWindow.of(PeriodUnit.WEEK, today).previous().previous()))
        assertEquals("This month", label(PeriodWindow.of(PeriodUnit.MONTH, today)))
        assertEquals("Last month", label(PeriodWindow.of(PeriodUnit.MONTH, today).previous()))
        assertEquals("Jan 2026", label(PeriodWindow.of(PeriodUnit.MONTH, today).previous().previous()))
        assertEquals("This year", label(PeriodWindow.of(PeriodUnit.YEAR, today)))
        assertEquals("Last year", label(PeriodWindow.of(PeriodUnit.YEAR, today).previous()))
        assertEquals("2024", label(PeriodWindow.of(PeriodUnit.YEAR, today).previous().previous()))
        assertEquals("All time", label(PeriodWindow.of(PeriodUnit.ALL, today)))
    }

    @Test
    fun `a custom period is its dates, with the year only when it isn't this one`() {
        assertEquals("2 Mar – 9 Mar", label(PeriodWindow.custom(LocalDate.of(2026, 3, 2), LocalDate.of(2026, 3, 9))))
        assertEquals("2 Mar – 9 Mar 2025", label(PeriodWindow.custom(LocalDate.of(2025, 3, 2), LocalDate.of(2025, 3, 9))))
        assertEquals("5 Mar", label(PeriodWindow.custom(LocalDate.of(2026, 3, 5), LocalDate.of(2026, 3, 5))))
    }
}
