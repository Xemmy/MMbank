package com.xemmy.mmbank.ui.util

import org.junit.Assert.assertEquals
import org.junit.Test

class FormatTest {

    @Test
    fun `asMoneyWhole drops the cents and rounds to the nearest unit`() {
        assertEquals("18,269 AED", 18269.49.asMoneyWhole("AED"))
        assertEquals("18,270 AED", 18269.50.asMoneyWhole("AED"))
        assertEquals("0 AED", 0.0.asMoneyWhole("AED"))
    }

    @Test
    fun `where room is short an amount is tried in full first, then without cents`() {
        assertEquals(listOf("1,234.50 AED", "1,235 AED"), moneyTexts(1234.5, "AED"))
        // Yen has no cents to drop, and a coin rounded to a whole one would say 0.
        assertEquals(listOf("1,235 JPY"), moneyTexts(1234.5, "JPY"))
        assertEquals(listOf("0.00012345 BTC"), moneyTexts(0.00012345, "BTC"))
    }

    @Test
    fun `a negative amount has the same minus as every other amount`() {
        assertEquals("−4,470 AED", (-4470.32).asMoneyWhole("AED"))
        assertEquals("−23,690.05 AED", (-23690.05).asMoney("AED"))
    }

    @Test
    fun `an amount that rounds to 0 is not negative`() {
        assertEquals("0.00 AED", (-0.001).asMoney("AED"))
        assertEquals("0 AED", (-0.4).asMoneyWhole("AED"))
        assertEquals("−0.01 AED", (-0.01).asMoney("AED"))
        assertEquals("−0.00001 BTC", (-0.00001).asMoney("BTC"))
    }

    @Test
    fun `asMoneyWholeOrMask masks when hidden`() {
        assertEquals(AMOUNT_MASK, 18269.49.asMoneyWholeOrMask("AED", hidden = true))
        assertEquals("18,269 AED", 18269.49.asMoneyWholeOrMask("AED", hidden = false))
    }

    @Test
    fun `messageText masks the figures in an SMS only when hidden`() {
        assertEquals("AED $AMOUNT_MASK at X", messageText("AED 125.50 at X", hidden = true))
        assertEquals("AED 125.50 at X", messageText("AED 125.50 at X", hidden = false))
    }

    @Test
    fun `asMoneyWhole still splits cleanly for the AmountText typography`() {
        val display = 22739.90.asMoneyWhole("AED")
        assertEquals(MoneyParts("22,740", "AED"), splitMoneyDisplay(display))
    }

    @Test
    fun `fiat currencies use their ISO fraction digits`() {
        assertEquals("1,234.50 AED", 1234.5.asMoney("AED"))
        assertEquals("1,235 JPY", 1234.5.asMoney("JPY"))
        assertEquals("1.235 KWD", 1.2349.asMoney("KWD"))
    }

    @Test
    fun `crypto keeps up to 8 decimals and is not rounded to 0_00`() {
        assertEquals("0.00012345 BTC", 0.00012345.asMoney("BTC"))
        assertEquals("1.50 USDT", 1.5.asMoney("USDT"))
    }

    @Test
    fun `unknown currency code falls back to 2 decimals`() {
        assertEquals(2, fractionDigitsFor("ZZZZ"))
        assertEquals("3.10 ZZZZ", 3.1.asMoney("ZZZZ"))
    }
}
