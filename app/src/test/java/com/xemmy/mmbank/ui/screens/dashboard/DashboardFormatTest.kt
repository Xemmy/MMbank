package com.xemmy.mmbank.ui.screens.dashboard

import com.xemmy.mmbank.domain.model.TransactionDirection
import com.xemmy.mmbank.domain.model.TransactionKind
import com.xemmy.mmbank.ui.designsystem.moneyLabel
import com.xemmy.mmbank.ui.designsystem.moneyLabelWhole
import com.xemmy.mmbank.ui.util.AMOUNT_MASK
import java.math.BigDecimal
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class DashboardFormatTest {

    @Test
    fun `net worth shows amount, approximate prefix and mask`() {
        assertEquals("1,234.50 AED", netWorthDisplay(1234.5, "AED", approximate = false, hidden = false))
        assertEquals("≈ 1,234.50 AED", netWorthDisplay(1234.5, "AED", approximate = true, hidden = false))
        assertEquals("-10.00 USD", netWorthDisplay(-10.0, "USD", approximate = false, hidden = false))
    }

    @Test
    fun `hidden net worth is the mask even when approximate`() {
        val shown = netWorthDisplay(1234.5, "AED", approximate = true, hidden = true)
        assertEquals(AMOUNT_MASK, shown)
        assertFalse(shown.contains("1"))
    }

    @Test
    fun `home rows read a payment by its own kind`() {
        val credit = TransactionDirection.CREDIT
        val debit = TransactionDirection.DEBIT
        assertEquals(TransactionKind.INCOME, homeRowKind(TransactionKind.INCOME, credit))
        assertEquals(TransactionKind.SPEND, homeRowKind(TransactionKind.SPEND, debit))
        assertEquals(TransactionKind.REFUND, homeRowKind(TransactionKind.REFUND, credit))
        // Both legs of a move between the user's own accounts stay neutral.
        assertEquals(TransactionKind.TRANSFER, homeRowKind(TransactionKind.TRANSFER, debit))
        assertEquals(TransactionKind.TRANSFER, homeRowKind(TransactionKind.TRANSFER, credit))
        assertEquals(TransactionKind.CARD_PAYMENT, homeRowKind(TransactionKind.CARD_PAYMENT, debit))
        // A kind that contradicts the direction never colours money out as money in.
        assertEquals(TransactionKind.SPEND, homeRowKind(TransactionKind.INCOME, debit))
        assertEquals(TransactionKind.INCOME, homeRowKind(TransactionKind.SPEND, credit))
    }

    @Test
    fun `a correction shows the sign of its direction`() {
        val ten = BigDecimal("10")
        assertEquals(-10.0, homeRowAmount(ten, TransactionKind.ADJUSTMENT, TransactionDirection.DEBIT), 0.0)
        assertEquals(10.0, homeRowAmount(ten, TransactionKind.ADJUSTMENT, TransactionDirection.CREDIT), 0.0)
        assertEquals(10.0, homeRowAmount(ten, TransactionKind.SPEND, TransactionDirection.DEBIT), 0.0)
        assertEquals(10.0, homeRowAmount(ten, TransactionKind.TRANSFER, TransactionDirection.DEBIT), 0.0)
    }

    @Test
    fun `usd value label handles missing price and hiding`() {
        assertEquals("12.30 USD", usdValueLabel(BigDecimal("12.3"), hidden = false))
        assertEquals("—", usdValueLabel(null, hidden = false))
        assertEquals(AMOUNT_MASK, usdValueLabel(BigDecimal("12.3"), hidden = true))
        assertEquals(AMOUNT_MASK, usdValueLabel(null, hidden = true))
    }

    @Test
    fun `unassigned totals list one entry per currency`() {
        val totals = linkedMapOf("AED" to BigDecimal("10"), "USD" to BigDecimal("-5.5"))
        assertEquals("10.00 AED  -5.50 USD", unassignedTotalsLabel(totals, hidden = false))
        assertEquals("$AMOUNT_MASK  $AMOUNT_MASK", unassignedTotalsLabel(totals, hidden = true))
        assertEquals("", unassignedTotalsLabel(emptyMap(), hidden = false))
    }

    @Test
    fun `money labels keep sign, whole rounding and masking`() {
        assertEquals("-3.25 AED", moneyLabel(-3.25, "AED"))
        assertEquals("3.25 AED", moneyLabel(BigDecimal("3.25"), "AED", hidden = false))
        assertEquals(AMOUNT_MASK, moneyLabel(3.25, "AED", hidden = true))
        assertEquals("1,235 AED", moneyLabelWhole(1234.6, "AED"))
        assertEquals(AMOUNT_MASK, moneyLabelWhole(1234.6, "AED", hidden = true))
    }

    @Test
    fun `net worth exclusion note names only what is excluded`() {
        assertEquals(null, netWorthExclusionNote(false, false))
        assertEquals("Crypto excluded · change in Settings", netWorthExclusionNote(true, false))
        assertEquals("Credit cards excluded · change in Settings", netWorthExclusionNote(false, true))
        assertEquals("Crypto and credit cards excluded · change in Settings", netWorthExclusionNote(true, true))
    }
}
