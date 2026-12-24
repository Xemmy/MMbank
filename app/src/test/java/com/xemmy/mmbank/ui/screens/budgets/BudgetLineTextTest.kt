package com.xemmy.mmbank.ui.screens.budgets

import com.xemmy.mmbank.ui.util.AMOUNT_MASK
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test
import java.math.BigDecimal

class BudgetLineTextTest {

    @Test
    fun `shown line prints spent, cap and what is left`() {
        val text = budgetLineText(spent = 300.0, cap = 1250.0, currency = "AED", hidden = false)

        assertEquals("Spent 300.00 AED this month", text.spentSubtitle)
        assertEquals("1,250.00 AED", text.capLabel)
        assertEquals("950.00 AED left", text.statusLabel)
        assertEquals(0.24f, text.barFraction!!, 0.0001f)
    }

    @Test
    fun `shown line over its cap says by how much`() {
        val text = budgetLineText(spent = 130.0, cap = 100.0, currency = "AED", hidden = false)

        assertEquals("30.00 AED over", text.statusLabel)
        assertEquals(1.3f, text.barFraction!!, 0.0001f)
    }

    @Test
    fun `hidden line prints no amount and draws an empty bar`() {
        val text = budgetLineText(spent = 130.0, cap = 100.0, currency = "AED", hidden = true)

        assertEquals("Spent $AMOUNT_MASK this month", text.spentSubtitle)
        assertEquals(AMOUNT_MASK, text.capLabel)
        // Not "•••••• over": whether the budget is blown is itself a figure.
        assertEquals(AMOUNT_MASK, text.statusLabel)
        // A full red bar would give the amounts away, so no fill at all.
        assertEquals(0f, text.barFraction!!, 0f)
    }

    @Test
    fun `hidden text never contains a digit`() {
        val text = budgetLineText(spent = 42.5, cap = 80.0, currency = "AED", hidden = true)

        for (label in listOf(text.spentSubtitle, text.capLabel!!, text.statusLabel!!)) {
            assertFalse("leaked a figure: $label", label.any(Char::isDigit))
        }
    }

    @Test
    fun `no cap means no cap label, no bar and no status`() {
        for (hidden in listOf(false, true)) {
            val text = budgetLineText(spent = 75.0, cap = null, currency = "AED", hidden = hidden)

            assertNull(text.capLabel)
            assertNull(text.barFraction)
            assertNull(text.statusLabel)
        }
        assertEquals("Spent 75.00 AED this month", budgetLineText(75.0, null, "AED", hidden = false).spentSubtitle)
    }

    @Test
    fun `a zero cap is shown but gets no bar`() {
        val text = budgetLineText(spent = 75.0, cap = 0.0, currency = "AED", hidden = false)

        assertEquals("0.00 AED", text.capLabel)
        assertNull(text.barFraction)
        assertNull(text.statusLabel)
    }

    @Test
    fun `shown cap hint prints the monthly figure and the suggestion`() {
        val hint = capHint(BigDecimal("812.40"), BigDecimal("850"), "AED", hidden = false)

        assertEquals("You spend about 812.40 AED a month", hint.message)
        assertEquals("Use 850 AED", hint.buttonLabel)
        assertEquals(BigDecimal("850"), hint.suggestion)
    }

    @Test
    fun `hidden cap hint prints neither number but still carries the suggestion`() {
        val hint = capHint(BigDecimal("812.40"), BigDecimal("850"), "AED", hidden = true)

        assertEquals("You spend about $AMOUNT_MASK a month", hint.message)
        assertEquals("Use suggestion", hint.buttonLabel)
        // Tapping the button still fills the field with the real number.
        assertEquals(BigDecimal("850"), hint.suggestion)
    }
}
