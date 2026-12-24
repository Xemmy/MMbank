package com.xemmy.mmbank.ui.designsystem

import com.xemmy.mmbank.util.AmountInput
import java.math.BigDecimal
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class MoneyInputTest {
    @Test
    fun `parses plain, leading-dot and grouped amounts`() {
        assertEquals(BigDecimal("125.50"), parseMoneyInput("125.50"))
        assertEquals(BigDecimal("0.5"), parseMoneyInput(".5"))
        assertEquals(BigDecimal("1250.50"), parseMoneyInput("1,250.50"))
        assertEquals(BigDecimal("12"), parseMoneyInput(" 12 "))
    }

    @Test
    fun `rejects blank, negative and garbage`() {
        assertNull(parseMoneyInput(""))
        assertNull(parseMoneyInput("-5"))
        assertNull(parseMoneyInput("abc"))
        assertNull(parseMoneyInput("1.2.3"))
        assertNull(parseMoneyInput("1,2,3"))
        assertNull(parseMoneyInput(",5"))
        assertNull(parseMoneyInput("12,3456"))
    }

    /** A number pad set to a European language has a comma and no point. */
    @Test
    fun `a comma before one or two digits is the decimal mark, as everywhere else in the app`() {
        listOf("12,5", "12,50", "1.250,50", "1250,5", "1,250", "1,250.50", "125.5").forEach { typed ->
            assertEquals(typed, 0, AmountInput.parse(typed)!!.compareTo(parseMoneyInput(typed)!!))
        }
        assertEquals(BigDecimal("12.50"), parseMoneyInput("12,50"))
        assertNull(moneyFieldError("12,50"))
        assertEquals("1.250,50", sanitizeMoneyInput("1.250,50"))
    }

    @Test
    fun `a balance keeps the minus in front`() {
        assertEquals("-300", sanitizeSignedMoneyInput("-300"))
        assertEquals("-300.5", sanitizeSignedMoneyInput(" \u2212300.5 AED"))
        assertEquals("a minus further on is dropped", "300", sanitizeSignedMoneyInput("300-"))
        assertEquals("behind a direction mark", "-12", sanitizeSignedMoneyInput("\u200E-12"))
        assertEquals("-", sanitizeSignedMoneyInput("-"))
    }

    @Test
    fun `the plus or minus button changes the sign`() {
        assertEquals("-12", flipSign("12"))
        assertEquals("12", flipSign("-12"))
        assertEquals("-", flipSign(""))
        assertEquals("", flipSign("-"))
    }

    @Test
    fun `sanitize keeps digits commas and one dot`() {
        assertEquals("1,250.5", sanitizeMoneyInput("1,250.5"))
        assertEquals("12.50", sanitizeMoneyInput("a1 2.5-0"))
        assertEquals("1.23", sanitizeMoneyInput("1.2.3"))
    }

    @Test
    fun `error rules`() {
        assertNull(moneyFieldError(""))
        assertEquals(MONEY_FIELD_HINT, moneyFieldError("", required = true))
        assertEquals(MONEY_FIELD_HINT, moneyFieldError("abc"))
        assertEquals("Amount must be greater than 0", moneyFieldError("0"))
        assertNull("a person who owes nothing", moneyFieldError("0", allowZero = true))
        assertEquals("Use at most 2 decimal places", moneyFieldError("1.234"))
        assertEquals("Use a whole number", moneyFieldError("1.5", maxFractionDigits = 0))
        assertNull(moneyFieldError("125.50"))
        assertNull(moneyFieldError("1.234", maxFractionDigits = 3))
    }

    @Test
    fun `indian grouping and arabic digits read as the full amount`() {
        assertEquals(BigDecimal("100000"), parseMoneyInput("1,00,000"))
        assertEquals(BigDecimal("1234567.50"), parseMoneyInput("12,34,567.50"))
        assertEquals(BigDecimal("1250.5"), parseMoneyInput("١٬٢٥٠٫٥"))
        assertEquals("1250.5", sanitizeMoneyInput("١٢٥٠٫٥"))
        assertNull(moneyFieldError("١٢٥٫٥٠"))
    }
}
