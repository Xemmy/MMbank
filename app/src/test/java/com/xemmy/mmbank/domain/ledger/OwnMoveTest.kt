package com.xemmy.mmbank.domain.ledger

import com.xemmy.mmbank.domain.account.NetWorthScope
import com.xemmy.mmbank.domain.model.Account
import com.xemmy.mmbank.domain.model.AccountType
import com.xemmy.mmbank.domain.model.AssignmentSource
import com.xemmy.mmbank.domain.model.SpendingCategory
import com.xemmy.mmbank.domain.model.Transaction
import com.xemmy.mmbank.domain.model.TransactionDirection
import com.xemmy.mmbank.domain.model.TransactionDirection.CREDIT
import com.xemmy.mmbank.domain.model.TransactionDirection.DEBIT
import com.xemmy.mmbank.domain.model.TransactionKind
import com.xemmy.mmbank.domain.model.TransactionSource
import java.math.BigDecimal
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OwnMoveTest {

    private val t0 = 1_800_000_000_000L
    private val hour = 60L * 60 * 1000

    private val current = Account(id = 1, name = "Current", type = AccountType.CHECKING, currencyCode = "AED", createdAt = 0)
    private val savings = Account(id = 2, name = "Savings", type = AccountType.SAVINGS, currencyCode = "AED", createdAt = 0)
    private val card = Account(id = 3, name = "Card", type = AccountType.CREDIT_CARD, currencyCode = "AED", createdAt = 0)
    private val usd = Account(id = 4, name = "Forex", type = AccountType.INVESTMENT, currencyCode = "USD", createdAt = 0)
    private val accounts = listOf(current, savings, card, usd)
    private val byId = accounts.associateBy { it.id }
    private val types = accounts.associate { it.id to it.type }

    private val sent = "You have sent AED 500.00 to Sara Ali."
    private val debited = "AED 500.00 has been debited from your account XXX0001. Available balance is AED 9,000.00"

    private fun tx(
        id: Long,
        raw: String? = sent,
        direction: TransactionDirection = DEBIT,
        amount: String = "500.00",
        account: Long? = 1,
        merchant: String? = null,
        at: Long = t0,
        kind: TransactionKind = TransactionKind.defaultFor(direction),
        kindUserSet: Boolean = false,
        linked: Long? = null,
        currency: String = "AED",
        categoryId: Long? = 9,
        categorySource: AssignmentSource = AssignmentSource.KEYWORD,
        spending: SpendingCategory = SpendingCategory.TRANSFERS,
        copies: String? = null,
        rule: String? = null,
    ) = Transaction(
        id = id, accountId = account, amount = BigDecimal(amount), currencyCode = currency, direction = direction,
        merchant = merchant, source = TransactionSource.SMS, sender = "ADCB", rawMessage = raw, matchedRuleName = rule,
        timestampMillis = at, kind = kind, kindUserSet = kindUserSet, linkedTransactionId = linked, categoryId = categoryId,
        categorySource = categorySource, spendingCategory = spending, captureCopies = copies,
    )

    // --- Which payments ask ---

    @Test fun `a bank transfer nobody filed asks where it went`() {
        assertTrue(OwnMove.asks(tx(1)))
        assertTrue(OwnMove.asks(tx(1, raw = debited, categoryId = null, categorySource = AssignmentSource.DEFAULT, spending = SpendingCategory.UNCATEGORIZED)))
        assertTrue(OwnMove.asks(tx(1, raw = "تم بنجاح تسجيل طلبك للتحويل النقدي ل AED500.00 من حسابك رقم XXX0001")))
        assertTrue(OwnMove.asks(tx(1, raw = "تم بنجاح إنجاز المعاملة رقم: Dr. مبلغ: AED 500.00 على حسابك رقم. XXX0001")))
        // The deduction names somebody, and the order it was merged with said "transfer".
        val heard = CaptureCopies.encode(listOf(CaptureCopies.Copy("sms", "1", Half.ORDER)))
        assertTrue(OwnMove.asks(tx(1, raw = debited, merchant = "Sara Ali", copies = heard)))
    }

    @Test fun `a payment already answered or filed doesn't ask`() {
        assertFalse(OwnMove.asks(tx(1, categorySource = AssignmentSource.USER)))
        assertFalse(OwnMove.asks(tx(1, categorySource = AssignmentSource.LEARNED)))
        assertFalse(OwnMove.asks(tx(1, kindUserSet = true)))
        assertFalse(OwnMove.asks(tx(1, linked = 2)))
        assertFalse(OwnMove.asks(tx(1, kind = TransactionKind.TRANSFER)))
        // A category the shop list or a keyword gave for something else: it is spending there.
        assertFalse(OwnMove.asks(tx(1, spending = SpendingCategory.SHOPPING)))
    }

    @Test fun `a card purchase, a fee, a salary, a refund or a typed payment doesn't ask`() {
        assertFalse(OwnMove.asks(tx(1, raw = "Your card ending 1234 was used for AED 500.00 at CARREFOUR")))
        assertFalse(OwnMove.asks(tx(1, raw = "AED 5.00 transfer fee has been debited from your account XXX0001", amount = "5.00")))
        assertFalse(OwnMove.asks(tx(1, raw = "Charges for your outward transfer AED 5.00 have been debited", amount = "5.00")))
        assertFalse(OwnMove.asks(tx(1, raw = "Salary transfer of AED 500.00 has been credited to your account", direction = CREDIT)))
        assertFalse(OwnMove.asks(tx(1, raw = "AED 500.00 refund received from Noon", direction = CREDIT)))
        assertFalse(OwnMove.asks(tx(1, raw = debited, merchant = "Netflix")))
        assertFalse(OwnMove.asks(tx(1, raw = null)))
    }

    @Test fun `money in from a transfer asks where it came from`() {
        assertTrue(OwnMove.asks(tx(1, raw = "You have received AED 500.00 from Omar Haddad.", direction = CREDIT)))
        assertTrue(OwnMove.asks(tx(1, raw = "Transfer of AED 500.00 has been credited to your account XXX0001", direction = CREDIT)))
    }

    // --- The other side in Activity ---

    private fun candidates(of: Transaction, vararg rows: Transaction) =
        OwnMove.candidates(of, rows.toList(), types) { other ->
            if (other.currencyCode == "USD") other.amount.multiply(BigDecimal("3.6725")) else other.amount
        }.map { it.id }

    @Test fun `the other side is close in time and value, on another account`() {
        val out = tx(1)
        val arrived = tx(2, direction = CREDIT, account = 2, at = t0 + hour)
        val nearer = tx(3, direction = CREDIT, account = null, at = t0 + 60_000, amount = "490.00")
        assertEquals(listOf(3L, 2L), candidates(out, arrived, nearer))
        assertEquals(
            emptyList<Long>(),
            candidates(
                out,
                arrived.copy(accountId = 1),
                arrived.copy(timestampMillis = t0 + 25 * hour),
                arrived.copy(amount = BigDecimal("479.00")),
                arrived.copy(linkedTransactionId = 7),
                arrived.copy(kindUserSet = true),
                arrived.copy(direction = DEBIT),
                arrived.copy(historyOnly = true),
                // Money spent on a card is never the other side of money in.
                tx(4, direction = DEBIT, account = 3),
            ),
        )
        // In another currency: 136 USD is 499.46 AED.
        assertEquals(listOf(5L), candidates(out, tx(5, direction = CREDIT, account = 4, amount = "136.00", currency = "USD")))
    }

    @Test fun `the account used last for this one comes first`() {
        val rows = listOf(
            tx(10, account = 1, linked = 11, at = t0 - 2 * hour), tx(11, direction = CREDIT, account = 4, linked = 10),
            tx(12, account = 1, linked = 13, at = t0 - hour), tx(13, direction = CREDIT, account = 3, linked = 12),
            // Another account's history doesn't count.
            tx(14, account = 2, linked = 15), tx(15, direction = CREDIT, account = 4, linked = 14),
        )
        assertEquals(listOf(3L, 4L, 2L), OwnMove.destinations(tx(1), accounts, rows).map { it.id })
    }

    // --- What an answer changes ---

    private fun plan(answer: OwnMove.Answer, vararg rows: Transaction, other: Transaction? = null) =
        OwnMove.plan(rows.toList(), answer, byId, other)

    @Test fun `someone else keeps it spending and stops asking`() {
        val row = plan(OwnMove.Answer.SomeoneElse, tx(1)).changed.single()
        assertEquals(TransactionKind.SPEND, row.kind)
        assertTrue(row.kindUserSet)
        assertFalse(OwnMove.asks(row))
    }

    @Test fun `mine but not in the app is no spending, and a payment in no account needs none`() {
        val row = plan(OwnMove.Answer.NotInApp, tx(1, account = null)).changed.single()
        assertEquals(TransactionKind.TRANSFER, row.kind)
        assertTrue(row.historyOnly)
        assertFalse(plan(OwnMove.Answer.NotInApp, tx(1)).changed.single().historyOnly)

        val exchanged = plan(OwnMove.Answer.Exchange("Binance"), tx(1)).changed.single()
        assertEquals(TransactionKind.TRANSFER, exchanged.kind)
        assertEquals("To Binance", exchanged.note)
    }

    @Test fun `one of my accounts gets the other side`() {
        val done = plan(OwnMove.Answer.ToAccount(2), tx(1, merchant = "Sara Ali"))
        assertEquals(TransactionKind.TRANSFER, done.changed.single().kind)
        val (of, leg) = done.added.single()
        assertEquals(1L, of)
        assertEquals(2L, leg.accountId)
        assertEquals(CREDIT, leg.direction)
        assertEquals(0, BigDecimal("500.00").compareTo(leg.amount))
        assertEquals(t0, leg.timestampMillis)
        assertEquals(OwnMove.LABEL, leg.matchedRuleName)
        assertEquals("Transfer from Current", leg.merchant)
    }

    @Test fun `onto a card it is a card payment, and money in comes out of the account picked`() {
        val paid = plan(OwnMove.Answer.ToAccount(3), tx(1))
        assertEquals(TransactionKind.CARD_PAYMENT, paid.changed.single().kind)
        assertEquals(TransactionKind.CARD_PAYMENT, paid.added.single().second.kind)

        val back = plan(OwnMove.Answer.ToAccount(2), tx(1, direction = CREDIT, raw = "Transfer of AED 500.00 credited"))
        assertEquals(DEBIT, back.added.single().second.direction)
        assertEquals(2L, back.added.single().second.accountId)
    }

    @Test fun `another currency takes the amount that arrived, and the same account takes nothing`() {
        assertTrue(plan(OwnMove.Answer.ToAccount(4), tx(1)).isEmpty)
        val (_, leg) = plan(OwnMove.Answer.ToAccount(4, mapOf(1L to BigDecimal("136.00"))), tx(1)).added.single()
        assertEquals("USD", leg.currencyCode)
        assertEquals(0, BigDecimal("136.00").compareTo(leg.amount))
        assertTrue(plan(OwnMove.Answer.ToAccount(1), tx(1)).isEmpty)
    }

    @Test fun `several payments at once each get their side`() {
        val done = plan(OwnMove.Answer.ToAccount(2), tx(1), tx(2, amount = "70.00"), tx(3, linked = 9))
        assertEquals(listOf(1L, 2L), done.added.map { it.first })
    }

    @Test fun `a row already there is linked, and nothing is added`() {
        val arrived = tx(2, direction = CREDIT, account = 2)
        val done = plan(OwnMove.Answer.Existing(2), tx(1), other = arrived)
        assertTrue(done.added.isEmpty())
        assertEquals(listOf(2L, 1L), done.changed.map { it.linkedTransactionId })
        assertTrue(done.changed.all { it.kind == TransactionKind.TRANSFER && it.kindUserSet })
    }

    // --- A message that arrives for an added side ---

    private val side = tx(
        20, raw = null, direction = CREDIT, account = 2, linked = 1, kind = TransactionKind.TRANSFER, kindUserSet = true,
        rule = OwnMove.LABEL, categoryId = null,
    )

    @Test fun `the bank's message of an added side takes its place`() {
        val arrived = tx(30, raw = "AED 500.00 has been credited to your account XXX0002", direction = CREDIT, account = 2, at = t0 + 30 * hour)
        assertNotNull(OwnMove.replacedBy(arrived, listOf(side)))
        assertNotNull(OwnMove.replacedBy(arrived.copy(amount = BigDecimal("495.00")), listOf(side)))
    }

    @Test fun `money of its own never takes a side's place`() {
        val arrived = tx(30, raw = "AED 500.00 has been credited to your account XXX0002", direction = CREDIT, account = 2)
        listOf(
            arrived.copy(accountId = 4),
            arrived.copy(amount = BigDecimal("400.00")),
            arrived.copy(timestampMillis = t0 + 73 * hour),
            arrived.copy(rawMessage = "Salary of AED 500.00 has been credited to your account XXX0002"),
            arrived.copy(rawMessage = "AED 500.00 cash deposit to your account XXX0002"),
            arrived.copy(rawMessage = "AED 500.00 received at Noon", merchant = "Noon"),
            arrived.copy(kind = TransactionKind.REFUND),
        ).forEach { assertNull("${it.rawMessage} ${it.amount}", OwnMove.replacedBy(it, listOf(side))) }
        // Money back from the account: a purchase of the same amount is not the transfer out.
        val back = side.copy(direction = DEBIT)
        assertNull(OwnMove.replacedBy(tx(31, raw = "AED 500.00 spent at CARREFOUR", account = 2, merchant = "CARREFOUR"), listOf(back)))
        assertNotNull(OwnMove.replacedBy(tx(32, raw = "Transfer of AED 500.00 from your account XXX0002", account = 2), listOf(back)))
    }

    // --- What the question offers, and the connected exchange ---

    private val binance = Account(id = 5, name = "My Binance", type = AccountType.CRYPTO_SPOT, currencyCode = "USDT", createdAt = 0)

    private fun choices(list: List<Account>, vararg ids: Long) =
        OwnMove.choices(ids.toList(), listOf(tx(1), tx(2, direction = CREDIT, account = 2)), list, "Binance") { amount, from, to ->
            if (from == to) amount else null
        }

    @Test fun `a connected exchange is offered unless an account stands for it`() {
        assertEquals("Binance", choices(accounts, 1)!!.exchange)
        assertNull(choices(accounts + binance, 1)!!.exchange)
        val one = choices(accounts, 1)!!
        assertEquals(listOf(2L), one.candidates.map { it.id })
        assertEquals(listOf(2L, 3L, 4L), one.accounts.map { it.id })
        assertNull(one.arriving.getValue(4))
        assertFalse(one.incoming)
        // Several payments: no suggestion, and every account is offered.
        val several = choices(accounts, 1, 2)!!
        assertTrue(several.candidates.isEmpty())
        assertEquals(4, several.accounts.size)
        assertNull(choices(accounts, 99))
    }

    @Test fun `an account kept by hand for the connected exchange is counted once`() {
        assertTrue(NetWorthScope.counts(binance))
        assertFalse(NetWorthScope.counts(binance, exchangeAdded = true))
        assertTrue(NetWorthScope.counts(current, exchangeAdded = true))
        // A card at the exchange is not where its balance is kept.
        assertTrue(NetWorthScope.counts(binance.copy(type = AccountType.CREDIT_CARD), exchangeAdded = true))
        assertFalse(NetWorthScope.counts(binance.copy(name = "Wallet", bankName = "Binance"), exchangeAdded = true))
    }
}
