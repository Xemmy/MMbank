package com.xemmy.mmbank.util

import java.math.BigDecimal
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AmountInputTest {
    private fun p(s: String) = AmountInput.parse(s)

    @Test
    fun decimalCommaIsNotMultipliedByHundred() {
        assertEquals(0, BigDecimal("12.50").compareTo(p("12,50")))
        assertEquals(0, BigDecimal("0.5").compareTo(p("0,5")))
    }

    @Test
    fun thousandsSeparatorsAreStripped() {
        assertEquals(0, BigDecimal("1250").compareTo(p("1,250")))
        assertEquals(0, BigDecimal("1250.50").compareTo(p("1,250.50")))
        assertEquals(0, BigDecimal("1234567").compareTo(p("1,234,567")))
    }

    @Test
    fun europeanFormatIsRead() {
        assertEquals(0, BigDecimal("1250.50").compareTo(p("1.250,50")))
        assertEquals(0, BigDecimal("1250000").compareTo(p("1.250.000")))
    }

    @Test
    fun spacesAndSignAreHandled() {
        assertEquals(0, BigDecimal("2000").compareTo(p("2 000")))
        assertEquals(0, BigDecimal("-300").compareTo(p(" -300 ")))
        assertEquals(0, BigDecimal("2000").compareTo(p("2 000")))
    }

    @Test
    fun blankAndGarbageAreNull() {
        assertNull(p(""))
        assertNull(p("  "))
        assertNull(p("abc"))
    }

    @Test
    fun arabicKeyboardNumbersAreRead() {
        assertEquals(0, BigDecimal("12.5").compareTo(p("١٢٫٥")))
        assertEquals(0, BigDecimal("1250.50").compareTo(p("١٬٢٥٠٫٥٠")))
        assertEquals(0, BigDecimal("300").compareTo(p("۳۰۰")))
        assertEquals(0, BigDecimal("125.50").compareTo(p("\u200F125.50")))
        assertEquals("7.5%", AmountInput.ascii("٧٫٥٪"))
        assertEquals("1,250", AmountInput.ascii("١٬٢٥٠"))
    }

    @Test
    fun wholeNumbersReadArabicDigits() {
        assertEquals(25, AmountInput.wholeNumber("٢٥"))
        assertEquals(7, AmountInput.wholeNumber(" 7 "))
        assertNull(AmountInput.wholeNumber(""))
        assertNull(AmountInput.wholeNumber("1.5"))
    }

    @Test
    fun percentTakesSignCommaAndArabic() {
        assertEquals(8.0, AmountInput.percent("8%")!!, 0.0)
        assertEquals(7.5, AmountInput.percent(" 7,5 ")!!, 0.0)
        assertEquals(7.5, AmountInput.percent("٧٫٥٪")!!, 0.0)
        assertNull(AmountInput.percent(""))
        assertNull(AmountInput.percent("Infinity"))
        assertNull(AmountInput.percent("NaN"))
    }

    @Test
    fun fieldTextHasNoFloatNoiseOrExponent() {
        assertEquals("2976.43", AmountInput.fieldText(2976.4300000000003))
        assertEquals("12000000", AmountInput.fieldText(1.2E7))
        assertEquals("1234", AmountInput.fieldText(1234.0))
        assertEquals("0.1", AmountInput.fieldText(0.1))
        assertEquals("0", AmountInput.fieldText(0.0))
        assertEquals("0", AmountInput.fieldText(0.004))
        assertEquals("-12.5", AmountInput.fieldText(-12.5))
        assertEquals("", AmountInput.fieldText(Double.POSITIVE_INFINITY))
        assertEquals("", AmountInput.fieldText(Double.NaN))
    }

    @Test
    fun fieldTextOfAStoredAmountKeepsEveryDecimal() {
        assertEquals("100", AmountInput.fieldText(BigDecimal("100.00")))
        assertEquals("12.345", AmountInput.fieldText(BigDecimal("12.345")))
        assertEquals("5000", AmountInput.fieldText(BigDecimal("5E+3")))
        assertEquals("0", AmountInput.fieldText(BigDecimal("0.00")))
    }
}
