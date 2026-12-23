package com.xemmy.mmbank.ui.screens.accounts

import com.xemmy.mmbank.domain.account.AccountTimeline
import com.xemmy.mmbank.ui.util.AMOUNT_MASK
import java.math.BigDecimal
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AccountHistoryFormatTest {

    private val fmt: (BigDecimal) -> String = { it.toPlainString() + " AED" }

    @Test
    fun `amounts carry their sign`() {
        assertEquals("+12.50 AED", signedMoney(BigDecimal("12.50"), hidden = false, format = fmt))
        assertEquals("−12.50 AED", signedMoney(BigDecimal("-12.50"), hidden = false, format = fmt))
        assertEquals("+0 AED", signedMoney(BigDecimal.ZERO, hidden = false, format = fmt))
    }

    @Test
    fun `hidden balances show the mask and no sign`() {
        assertEquals(AMOUNT_MASK, signedMoney(BigDecimal("12.50"), hidden = true, format = fmt))
        assertEquals(AMOUNT_MASK, signedMoney(BigDecimal("-12.50"), hidden = true, format = fmt))
    }

    @Test
    fun `old to new values`() {
        assertEquals("A → B", valuesLabel("A", "B", sensitive = false, hidden = false))
        assertEquals("B", valuesLabel(null, "B", sensitive = false, hidden = false))
        assertEquals("A", valuesLabel("A", null, sensitive = false, hidden = false))
        assertNull(valuesLabel(null, null, sensitive = true, hidden = true))
    }

    @Test
    fun `values with amounts are masked only while hidden`() {
        assertEquals("1000 → 1250", valuesLabel("1000", "1250", sensitive = true, hidden = false))
        assertEquals(AMOUNT_MASK, valuesLabel("1000", "1250", sensitive = true, hidden = true))
        // A name is not an amount: it stays readable with balances hidden.
        assertEquals("Old → New", valuesLabel("Old", "New", sensitive = false, hidden = true))
    }

    @Test
    fun `stored amounts are shown as money, names are left alone`() {
        assertEquals("0 AED", valuesLabel(null, "0", sensitive = true, hidden = false, money = fmt))
        assertEquals("1000 AED → 1250.5 AED", valuesLabel("1000", "1250.5", sensitive = true, hidden = false, money = fmt))
        // A row that was edited describes itself in words; it is not a plain number.
        assertEquals("120 AED debit → 150 AED debit", valuesLabel("120 AED debit", "150 AED debit", sensitive = true, hidden = false, money = fmt))
        // An account can be called by a number, and that is still its name.
        assertEquals("4821 → 9930", valuesLabel("4821", "9930", sensitive = false, hidden = false, money = fmt))
        assertEquals(AMOUNT_MASK, valuesLabel(null, "0", sensitive = true, hidden = true, money = fmt))
    }

    @Test
    fun `the empty state says why`() {
        assertTrue(emptyMessage(AccountTimeline.Filter.ALL, 0).startsWith("Nothing here yet"))
        assertTrue(emptyMessage(AccountTimeline.Filter.BALANCE, 0).contains("Earlier changes weren't recorded"))
        assertEquals("Nothing under this filter.", emptyMessage(AccountTimeline.Filter.EDITS, 4))
    }
}
