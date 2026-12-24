package com.xemmy.mmbank.ui.screens.insights

import com.xemmy.mmbank.domain.filter.DateWindow
import com.xemmy.mmbank.domain.report.BucketFlow
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Test

/** The bars of the Spending and Cash flow detail screens: a short axis label, the full name for the readout. */
class PeriodBarsTest {

    private val day = DateWindow(LocalDate.of(2026, 12, 12), LocalDate.of(2026, 12, 12))
    private val month = DateWindow(LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 31))
    private val today = LocalDate.of(2026, 12, 23)

    @Test
    fun `a one-day bucket is a day, a longer one its month`() {
        assertEquals("12", bucketLabel(day))
        assertEquals("12 Dec", bucketName(day, today = today))
        assertEquals("12 Dec 2026", bucketName(day, today = LocalDate.of(2027, 1, 2)))
        assertEquals("Dec", bucketLabel(month))
        assertEquals("Dec 2026", bucketName(month))
    }

    @Test
    fun `bars keep the order, name each bucket and never go below zero`() {
        val bars = listOf(BucketFlow(day, income = 10.0, spend = -4.0), BucketFlow(month, income = 0.0, spend = 7.5)).toBars(today = today) { it.spend }
        assertEquals(listOf(0.0, 7.5), bars.map { it.value })
        assertEquals(listOf("12", "Dec"), bars.map { it.label })
        assertEquals(listOf("12 Dec", "Dec 2026"), bars.map { it.name })
    }
}
