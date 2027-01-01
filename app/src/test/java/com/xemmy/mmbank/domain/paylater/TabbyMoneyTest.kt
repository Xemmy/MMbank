package com.xemmy.mmbank.domain.paylater

import com.xemmy.mmbank.domain.ledger.CaptureDedupPolicy
import com.xemmy.mmbank.domain.ledger.TransactionKindDetector
import com.xemmy.mmbank.domain.model.Account
import com.xemmy.mmbank.domain.model.AccountType
import com.xemmy.mmbank.domain.model.CapturedMessage
import com.xemmy.mmbank.domain.model.Transaction
import com.xemmy.mmbank.domain.model.TransactionDirection
import com.xemmy.mmbank.domain.model.TransactionDirection.CREDIT
import com.xemmy.mmbank.domain.model.TransactionDirection.DEBIT
import com.xemmy.mmbank.domain.model.TransactionKind
import com.xemmy.mmbank.domain.model.TransactionSource
import com.xemmy.mmbank.domain.parser.BuiltInRules
import com.xemmy.mmbank.domain.parser.TransactionParser
import com.xemmy.mmbank.domain.usecase.TransferMatcher
import java.math.BigDecimal
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TabbyMoneyTest {

    private val app = "app.tabby.client"
    private val topUpText = "Your new balance is AED 2,600.00."
    private val cardText = "Your full Tabby Card statement will be ready on 06 Mar, 2027. Tap here for more details."
    private val orderText = "You have sent AED 2,500.00 to Sam Doe."

    private val parser = TransactionParser(BuiltInRules.all, fallbackCurrency = "AED")

    private fun parse(title: String, body: String, sender: String = app) =
        parser.parse(CapturedMessage(TransactionSource.PUSH_NOTIFICATION, sender, title, body, 0L))

    private fun tx(
        id: Long,
        direction: TransactionDirection,
        raw: String,
        sender: String,
        at: Long = 0,
        accountId: Long? = null,
        kind: TransactionKind = TransactionKind.defaultFor(direction),
    ) = Transaction(
        id = id, amount = BigDecimal("2500.00"), currencyCode = "AED", direction = direction, rawMessage = raw,
        sender = sender, source = TransactionSource.PUSH_NOTIFICATION, timestampMillis = at, accountId = accountId, kind = kind,
    )

    private val topUp = tx(1, CREDIT, topUpText, app, at = 30_000)
    private val bank = tx(2, DEBIT, orderText, "com.adcb.nexgen")
    private val cardPayment = tx(3, DEBIT, cardText, app, at = 150_000, kind = TransactionKind.CARD_PAYMENT)

    @Test
    fun `thanks for a card payment is read as one`() {
        val parsed = parse("Thanks for your payment of AED 2500.00", cardText)!!
        assertEquals(TabbyMoney.CARD_PAYMENT_RULE, parsed.matchedRuleName)
        assertEquals(DEBIT, parsed.direction)
        assertEquals(0, BigDecimal("2500").compareTo(parsed.amount))
        assertEquals("Tabby", parsed.merchant)
        val kind = TransactionKindDetector.detect(
            TransactionKindDetector.Input(
                direction = DEBIT, matchedRuleName = parsed.matchedRuleName, rawMessage = cardText, merchant = "Tabby",
            ),
        )
        assertEquals(TransactionKind.CARD_PAYMENT, kind)
        // Another app's words are not Tabby's.
        assertNotEquals(
            TabbyMoney.CARD_PAYMENT_RULE,
            parse("Thanks for your payment of AED 2500.00", cardText, "com.shop.app")?.matchedRuleName,
        )
    }

    @Test
    fun `the top-up is money into the Tabby balance`() {
        val parsed = parse("AED 2,500.00 received from SAM DOE", topUpText)!!
        assertEquals(CREDIT, parsed.direction)
        assertEquals(0, BigDecimal("2500").compareTo(parsed.amount))
        assertTrue(TabbyMoney.isTopUp(CREDIT, topUpText, app))
        assertFalse(TabbyMoney.isTopUp(CREDIT, topUpText, "com.adcb.nexgen"))
        assertFalse(TabbyMoney.isTopUp(DEBIT, topUpText, app))
        assertTrue(TabbyMoney.isCardPayment(DEBIT, cardText, app))
    }

    @Test
    fun `a top-up and the bank's transfer pair whichever comes first`() {
        assertEquals(bank, TransferMatcher.bestMatch(topUp, listOf(bank)))
        assertEquals(topUp, TransferMatcher.bestMatch(bank, listOf(topUp)))
    }

    @Test
    fun `a top-up with no transfer behind it stays money received`() {
        val shop = bank.copy(rawMessage = "Your card was used for AED 2,500.00 at CARREFOUR")
        assertNull(TransferMatcher.bestMatch(topUp, listOf(shop)))
        assertNull(TransferMatcher.bestMatch(topUp, listOf(bank.copy(timestampMillis = -20 * 60_000L))))
        assertNull(TransferMatcher.bestMatch(topUp, listOf(bank.copy(sender = app))))
    }

    @Test
    fun `the card payment never pairs with the top-up, only with a card`() {
        assertNull(TransferMatcher.bestMatch(cardPayment, listOf(topUp)))
        assertNull(TransferMatcher.bestMatch(topUp, listOf(cardPayment)))
        val onCard = tx(4, CREDIT, "Payment received", "x", accountId = 9)
        assertNull(TransferMatcher.bestMatch(cardPayment, listOf(onCard), mapOf(9L to AccountType.CHECKING)))
        assertEquals(onCard, TransferMatcher.bestMatch(cardPayment, listOf(onCard), mapOf(9L to AccountType.CREDIT_CARD)))
    }

    @Test
    fun `Tabby's money and the bank's transfer are never one payment recorded twice`() {
        fun side(t: Transaction) =
            CaptureDedupPolicy.Side(t.source, t.rawMessage, null, sender = t.sender, direction = t.direction)
        val other = tx(5, DEBIT, orderText, "com.adcb.nexgen")
        assertFalse(CaptureDedupPolicy.isDuplicate(side(other), 0, side(cardPayment), 60_000))
        assertFalse(CaptureDedupPolicy.isPossibleDuplicate(side(other), 0, side(cardPayment), 60_000))
        assertTrue(CaptureDedupPolicy.isPossibleDuplicate(side(other), 0, side(other.copy(sender = "com.other")), 60_000))
    }

    @Test
    fun `the one Tabby account of each sort is used`() {
        fun account(id: Long, name: String, type: AccountType, demo: Boolean = false) =
            Account(id = id, name = name, type = type, currencyCode = "AED", isDemo = demo)
        val accounts = listOf(
            account(1, "Tabby Cash", AccountType.CASH),
            account(2, "Tabby Card", AccountType.CREDIT_CARD),
            account(3, "Current", AccountType.CHECKING),
            account(4, "Tabby demo", AccountType.CASH, demo = true),
        )
        assertEquals(1L, TabbyMoney.balanceAccount(accounts, "AED")?.id)
        assertEquals(2L, TabbyMoney.cardAccount(accounts, "AED")?.id)
        assertNull(TabbyMoney.cardAccount(accounts, "USD"))
        assertNull(TabbyMoney.cardAccount(accounts + account(5, "Tabby two", AccountType.CREDIT_CARD), "AED"))
    }
}
