package com.xemmy.mmbank.ui.screens.upcoming

import com.xemmy.mmbank.domain.intelligence.UpcomingPayments
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WhenLabelTest {
    private val today = LocalDate.of(2026, 11, 12)

    private fun item(days: Long) = UpcomingPayments.Item(
        UpcomingPayments.Kind.BILL, "Rent", null, "AED", today.plusDays(days), days,
    )

    @Test fun `relative wording reads naturally in both directions`() {
        assertEquals("today · 12 Nov", whenLabel(item(0), today = today))
        assertEquals("tomorrow · 13 Nov", whenLabel(item(1), today = today))
        assertEquals("in 5 days · 17 Nov", whenLabel(item(5), today = today))
        assertEquals("1 day overdue · 11 Nov", whenLabel(item(-1), today = today))
        assertEquals("4 days overdue · 8 Nov", whenLabel(item(-4), today = today))
    }

    @Test
    fun theAmountMovesUnderTheNameWhenTheTextIsTooLargeForTheScreen() {
        assertTrue(amountFitsBeside(widthDp = 411, fontScale = 1f))
        assertTrue(amountFitsBeside(widthDp = 360, fontScale = 1f))
        assertFalse(amountFitsBeside(widthDp = 360, fontScale = 1.3f))
        assertFalse(amountFitsBeside(widthDp = 320, fontScale = 1f))
    }
}
