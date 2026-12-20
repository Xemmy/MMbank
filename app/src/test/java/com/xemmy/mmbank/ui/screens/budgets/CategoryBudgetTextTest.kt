package com.xemmy.mmbank.ui.screens.budgets

import com.xemmy.mmbank.domain.budget.CategoryBudgetCalculator
import com.xemmy.mmbank.domain.budget.CategoryBudgetCalculator.BudgetState
import com.xemmy.mmbank.domain.model.Category
import com.xemmy.mmbank.ui.util.AMOUNT_MASK
import java.math.BigDecimal
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class CategoryBudgetTextTest {

    private fun status(spent: String, cap: String = "100.00", carriedOver: String = "0") =
        CategoryBudgetCalculator.statusFor(
            Category(id = 1L, name = "Groceries", icon = "🛒", colorHex = "#4CAF50", monthlyCap = BigDecimal(cap)),
            spent = BigDecimal(spent),
            carriedOver = BigDecimal(carriedOver),
        )!!

    @Test
    fun `shown line prints spent, cap and what is left`() {
        val text = categoryBudgetText(status("30.00"), "AED", hidden = false)

        assertEquals("30.00 AED", text.spent)
        assertEquals("100.00 AED", text.cap)
        assertEquals("70.00 AED left", text.status)
        assertEquals(0.3f, text.barFraction, 0.0001f)
        assertEquals(BudgetState.UNDER, text.state)
        assertNull(text.carriedOver)
    }

    @Test
    fun `shown line over its cap says over budget and keeps its warning state`() {
        val text = categoryBudgetText(status("150.00"), "AED", hidden = false)

        assertEquals("over budget", text.status)
        assertEquals(1.5f, text.barFraction, 0.0001f)
        assertEquals(BudgetState.OVER, text.state)
        assertEquals(BudgetState.NEAR, categoryBudgetText(status("85.00"), "AED", hidden = false).state)
    }

    @Test
    fun `shown line names the carried over amount`() {
        val text = categoryBudgetText(status("90.00", carriedOver = "40.00"), "AED", hidden = false)

        assertEquals("140.00 AED", text.cap)
        assertEquals("Includes 40.00 AED carried over from earlier months", text.carriedOver)
    }

    @Test
    fun `hidden line prints no amount, an empty bar and a quiet state`() {
        // Past its cap: the bar length and the red colour would each give the figure away.
        val text = categoryBudgetText(status("150.00", carriedOver = "40.00"), "AED", hidden = true)

        assertEquals(AMOUNT_MASK, text.spent)
        assertEquals(AMOUNT_MASK, text.cap)
        // Not "over budget": whether the cap is blown is itself a figure.
        assertEquals(AMOUNT_MASK, text.status)
        assertEquals(0f, text.barFraction, 0f)
        assertEquals(BudgetState.UNDER, text.state)
        assertEquals("Includes $AMOUNT_MASK carried over from earlier months", text.carriedOver)
    }

    @Test
    fun `hidden text never contains a digit`() {
        for (spent in listOf("0.00", "42.50", "100.00", "250.00")) {
            val text = categoryBudgetText(status(spent, carriedOver = "12.00"), "AED", hidden = true)

            for (label in listOfNotNull(text.spent, text.cap, text.status, text.carriedOver)) {
                assertFalse("leaked a figure: $label", label.any(Char::isDigit))
            }
        }
    }

    @Test
    fun `no carried over line without a carry in either mode`() {
        for (hidden in listOf(false, true)) {
            assertNull(categoryBudgetText(status("10.00"), "AED", hidden).carriedOver)
        }
        assertNotNull(categoryBudgetText(status("10.00", carriedOver = "5.00"), "AED", true).carriedOver)
    }

    @Test
    fun `the not counted notice keeps its currencies and hides the amounts`() {
        val uncounted = mapOf("USD" to BigDecimal("45"), "EUR" to BigDecimal("12.5"))

        assertEquals(
            "Not counted toward caps: EUR 12.50, USD 45.00 (no exchange rate)",
            CategoryBudgetCalculator.uncountedNotice(uncounted),
        )
        val masked = CategoryBudgetCalculator.uncountedNotice(uncounted, mask = AMOUNT_MASK)!!
        assertEquals("Not counted toward caps: EUR $AMOUNT_MASK, USD $AMOUNT_MASK (no exchange rate)", masked)
        assertNull(CategoryBudgetCalculator.uncountedNotice(emptyMap(), mask = AMOUNT_MASK))
    }
}
