package com.xemmy.mmbank.ui.screens.transactions

import com.xemmy.mmbank.R
import com.xemmy.mmbank.domain.model.Transaction
import com.xemmy.mmbank.domain.model.TransactionDirection
import com.xemmy.mmbank.domain.model.TransactionKind
import com.xemmy.mmbank.domain.model.TransactionSource
import com.xemmy.mmbank.ui.designsystem.MoneyTone
import java.math.BigDecimal
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ActivityRowTextTest {

    private fun tx(
        merchant: String? = "Carrefour",
        sender: String? = "ADCBAlert",
        suffix: String? = "1234",
        accountId: Long? = null,
        kind: TransactionKind = TransactionKind.SPEND,
        direction: TransactionDirection = TransactionDirection.DEBIT,
        raw: String? = "AED 10 spent",
        historyOnly: Boolean = false,
    ) = Transaction(
        amount = BigDecimal("10"),
        currencyCode = "AED",
        direction = direction,
        source = TransactionSource.SMS,
        timestampMillis = 0L,
        merchant = merchant,
        sender = sender,
        accountNumberSuffix = suffix,
        accountId = accountId,
        kind = kind,
        rawMessage = raw,
        historyOnly = historyOnly,
    )

    private fun text(tx: Transaction, account: String? = null, bank: String? = "ADCB") =
        activityRowText(tx, account, bank, sourceName = "SMS", kindName = "Card payment", historyOnlyName = "History only", time = "9:41")

    @Test
    fun `a filed payment names the shop and its account, not the bank as well`() {
        val row = text(tx(accountId = 1L), account = "ADCB Current")
        assertEquals("Carrefour", row.title)
        assertEquals(listOf("9:41", "ADCB Current"), row.details)
        assertFalse(row.showsMessage)
    }

    @Test
    fun `a payment in no account says which bank and card it came from`() {
        assertEquals(listOf("9:41", "ADCB", "••1234"), text(tx()).details)
        assertEquals(listOf("9:41", "ADCBAlert"), text(tx(suffix = " "), bank = null).details)
        assertEquals(listOf("9:41", "ADCB", "••1234", "History only"), text(tx(historyOnly = true)).details)
    }

    @Test
    fun `Tabby's own payment set aside says where the money was, without the sender beside it`() {
        val row = tx(
            merchant = "Tabby", sender = "com.tabby.customer", suffix = null, historyOnly = true,
            raw = "We received your first payment of AED 30.60.",
        )
        assertEquals(listOf("9:41", "History only"), text(row, bank = null).details)
        assertEquals(R.string.tabby_balance, setAsideNameRes(row))
        assertEquals(
            R.string.tabby_paid_through,
            setAsideNameRes(row.copy(rawMessage = "Your AED 90.00 purchase at Homely is confirmed.", sender = "Tabby")),
        )
        assertEquals(R.string.transaction_filter_bar_history_only, setAsideNameRes(tx(historyOnly = true)))
    }

    @Test
    fun `split is not offered on a row in a split already or on Tabby's own payment`() {
        val spend = tx().copy(id = 5)
        assertTrue(offersSplit(spend, splitLine = null))
        assertFalse(offersSplit(spend, splitLine = "Split into 3 payments with Tabby"))
        val receipt = spend.copy(sender = "Tabby", rawMessage = "We received your first payment of AED 30.60.")
        assertFalse(offersSplit(receipt, splitLine = null))
        // The purchase itself still does: it opens the review of its payments.
        assertTrue(offersSplit(receipt.copy(rawMessage = "Your AED 90.00 purchase at Homely is confirmed."), splitLine = null))
    }

    @Test
    fun `a linked move is one line that names both accounts`() {
        val out = tx(accountId = 1L, kind = TransactionKind.TRANSFER).copy(id = 1, linkedTransactionId = 2)
        val into = tx(accountId = 2L, kind = TransactionKind.TRANSFER, direction = TransactionDirection.CREDIT)
            .copy(id = 2, linkedTransactionId = 1)
        val other = tx().copy(id = 3)
        val folded = foldMoves(listOf(into, out, other))
        assertEquals(listOf(1L, 3L), folded.rows.map { it.id })
        assertEquals(mapOf(1L to into), folded.arrivals)
        // Filtered to one side, that side is shown as it is.
        assertEquals(listOf(2L), foldMoves(listOf(into)).rows.map { it.id })
        assertTrue(foldMoves(listOf(into)).arrivals.isEmpty())

        val row = activityRowText(
            out, "Current", "ADCB", "SMS", "Transfer", "History only", "9:41", moveTitle = "Current → Savings", arrived = "135.00 USDT arrived",
        )
        assertEquals("Current → Savings", row.title)
        assertEquals(listOf("9:41", "Transfer", "135.00 USDT arrived"), row.details)
        assertFalse(row.showsMessage)
    }

    @Test
    fun `without a shop the bank is the title, once, and the message is shown`() {
        val row = text(tx(merchant = " "))
        assertEquals("ADCB", row.title)
        assertEquals(listOf("9:41", "••1234"), row.details)
        assertTrue(row.showsMessage)
        assertFalse(text(tx(merchant = null, raw = null)).showsMessage)
        assertEquals("SMS", text(tx(merchant = null, sender = null), bank = null).title)
    }

    @Test
    fun `the kind shows only when it is not plain spending or income`() {
        assertEquals(listOf("9:41", "Card payment", "ADCB Current"), text(tx(accountId = 1L, kind = TransactionKind.CARD_PAYMENT), account = "ADCB Current").details)
        // Not twice, when the title already says it.
        assertEquals(listOf("9:41", "ADCB Current"), text(tx(merchant = "Card payment received", accountId = 1L, kind = TransactionKind.CARD_PAYMENT), account = "ADCB Current").details)
        assertEquals(listOf("9:41", "ADCB Current"), text(tx(accountId = 1L, kind = TransactionKind.INCOME, direction = TransactionDirection.CREDIT), account = "ADCB Current").details)
    }

    @Test
    fun `amounts carry a real minus and stay neutral when no money was spent`() {
        assertEquals("−", signOf(tx()))
        assertEquals("+", signOf(tx(direction = TransactionDirection.CREDIT, kind = TransactionKind.INCOME)))
        assertEquals("", signOf(tx().copy(amount = BigDecimal.ZERO)))
        assertEquals(MoneyTone.OUT, rowMoneyTone(tx()))
        assertEquals(MoneyTone.NEUTRAL, rowMoneyTone(tx(kind = TransactionKind.TRANSFER)))
        assertEquals(MoneyTone.OUT, rowMoneyTone(tx().copy(excludeFromStats = true)))
    }

    @Test
    fun `the amount is read out by the way the money went`() {
        assertEquals("spent 10 dirhams", rowAmountSpoken(tx(), hidden = false))
        assertEquals("transferred 10 dirhams", rowAmountSpoken(tx(kind = TransactionKind.TRANSFER), hidden = false))
        // Filed as spending but the money came in: the way it went decides, like the sign on screen.
        assertEquals("received 10 dirhams", rowAmountSpoken(tx(direction = TransactionDirection.CREDIT), hidden = false))
        assertEquals("amount hidden", rowAmountSpoken(tx(), hidden = true))
    }

    @Test
    fun `the bank's own masking is not shown a second time`() {
        assertEquals(listOf("9:41", "ADCB", "••0001"), text(tx(suffix = "XXX0001")).details)
        assertEquals(listOf("9:41", "ADCB"), text(tx(suffix = "XXX")).details)
    }

    @Test
    fun `an account with a bank and a number is named by both`() {
        val account = com.xemmy.mmbank.domain.model.Account(
            id = 1, name = "Everyday current account", type = com.xemmy.mmbank.domain.model.AccountType.CHECKING,
            currencyCode = "AED", bankName = "ADCB", accountNumber = "XXX520001",
        )
        assertEquals("ADCB ••0001", shortAccountName(account))
        assertEquals("ADCB ••0617", shortAccountName(account.copy(accountNumber = "\u0660\u0666\u0661\u0667")))
        assertEquals("Everyday current account", shortAccountName(account.copy(accountNumber = null)))
        assertEquals("Everyday current account", shortAccountName(account.copy(bankName = " ")))
        assertEquals("Everyday current account", shortAccountName(account.copy(accountNumber = "12")))
    }
}
