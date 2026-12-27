package com.xemmy.mmbank.domain.intelligence

import com.xemmy.mmbank.domain.model.Bill
import com.xemmy.mmbank.domain.model.BillRecurrence
import com.xemmy.mmbank.domain.model.PayLaterInstallment
import com.xemmy.mmbank.domain.model.PayLaterPlan
import com.xemmy.mmbank.domain.model.Transaction
import com.xemmy.mmbank.domain.model.TransactionDirection
import com.xemmy.mmbank.domain.model.TransactionKind
import com.xemmy.mmbank.domain.model.TransactionSource
import java.math.BigDecimal
import org.junit.Assert.assertEquals
import org.junit.Test

class PaymentFinderTest {

    private val day = 24L * 60 * 60 * 1000
    private val now = 1_000 * day

    private fun tx(id: Long, amount: String, daysAgo: Long, merchant: String?, kind: TransactionKind = TransactionKind.SPEND) = Transaction(
        id = id, amount = BigDecimal(amount), currencyCode = "AED", direction = TransactionDirection.DEBIT,
        merchant = merchant, source = TransactionSource.SMS, timestampMillis = now - daysAgo * day, kind = kind,
    )

    private fun bill(id: Long = 1, name: String = "Rent", amount: String = "5000", dueIn: Long = 2, recurrence: BillRecurrence? = BillRecurrence.MONTHLY) =
        Bill(
            id = id, name = name, amount = BigDecimal(amount), currencyCode = "AED", recurrence = recurrence,
            nextDueDateMillis = now + dueIn * day, createdAt = 0,
        )

    private fun forBill(bill: Bill, vararg ledger: Transaction, all: List<Bill> = listOf(bill)) =
        PaymentFinder.forBill(bill, all, ledger.toList(), now).map { it.id }

    @Test
    fun `a bill offers payments to its name at any amount and others only at its amount`() {
        val found = forBill(
            bill(),
            tx(1, "5000", 1, "Cedar Properties"), tx(2, "4800", 3, "RENT"), tx(3, "120", 1, "Carrefour"),
            tx(4, "5000", 1, null, TransactionKind.TRANSFER),
        )
        assertEquals(setOf(1L, 2L, 4L), found.toSet())
        assertEquals("the bill's own name comes first", 2L, found.first())
    }

    @Test
    fun `money in, card payments, hidden history and other currencies are never a bill's payment`() {
        val found = forBill(
            bill(),
            tx(1, "5000", 1, "Rent").copy(direction = TransactionDirection.CREDIT),
            tx(2, "5000", 1, "Rent").copy(historyOnly = true),
            tx(3, "5000", 1, "Rent").copy(currencyCode = "USD"),
            tx(4, "5000", 1, "Rent").copy(linkedTransactionId = 9),
            tx(5, "5000", 1, "Rent").copy(isDemo = true),
        )
        assertEquals(emptyList<Long>(), found)
        assertEquals(
            "a sample bill is paid with sample payments only",
            listOf(5L),
            forBill(bill().copy(isDemo = true), tx(1, "5000", 1, "Rent"), tx(5, "5000", 1, "Rent").copy(isDemo = true)),
        )
    }

    @Test
    fun `last month's payment is not offered again`() {
        assertEquals(emptyList<Long>(), forBill(bill().copy(lastPaidMillis = now - 10 * day), tx(1, "5000", 10, "Rent"), tx(2, "5000", 12, "Rent")))
        assertEquals(emptyList<Long>(), forBill(bill(), tx(1, "5000", 28, "Rent")))
    }

    @Test
    fun `a late bill still finds what was paid around its due date`() {
        assertEquals(listOf(1L), forBill(bill(dueIn = -25), tx(1, "5000", 26, "Rent")))
    }

    @Test
    fun `a phone bill finds its provider and leaves the user's other line alone`() {
        val du = bill(name = "du home", amount = "300").copy(providerKey = "du", accountRef = "0001")
        val found = forBill(
            du,
            tx(1, "342.10", 1, "du").copy(billRef = "0001"),
            tx(2, "300", 1, "du").copy(billRef = "0002"),
            tx(3, "310", 2, "du"),
        )
        assertEquals(listOf(1L, 3L), found.sorted())
    }

    @Test
    fun `a payment another bill already took is left out`() {
        val mine = bill(id = 1, name = "Rent")
        val other = bill(id = 2, name = "Rent").copy(lastPaidMillis = now - day)
        assertEquals(listOf(2L), forBill(mine, tx(1, "5000", 1, "Rent"), tx(2, "5000", 2, "Rent"), all = listOf(mine, other)))
    }

    @Test
    fun `at most four are offered`() {
        val many = (1L..9L).map { tx(it, "5000", it, "Rent") }.toTypedArray()
        assertEquals(PaymentFinder.MAX_CANDIDATES, forBill(bill(), *many).size)
    }

    private val plan = PayLaterPlan(
        id = 1, merchant = "Glowhouse", provider = "Tabby", totalAmount = BigDecimal("400"), currencyCode = "AED",
        installmentCount = 4, sourceTransactionId = 7, createdAt = 0,
    )
    private val installments = listOf(
        PayLaterInstallment(id = 10, planId = 1, number = 1, amount = BigDecimal("100"), dueDateMillis = now - 30 * day, paidAtMillis = 1, paymentTransactionId = 8),
        PayLaterInstallment(id = 11, planId = 1, number = 2, amount = BigDecimal("100"), dueDateMillis = now),
    )

    private fun forInstallment(vararg ledger: Transaction, of: PayLaterPlan = plan) =
        PaymentFinder.forInstallment(of, installments[1], listOf(of), installments, ledger.toList(), now).map { it.id }

    @Test
    fun `a split offers rows of its amount, the provider's first`() {
        assertEquals(
            listOf(2L, 1L),
            forInstallment(tx(1, "100", 0, "Carrefour"), tx(2, "100.40", 3, "Tabby"), tx(3, "150", 0, "Tabby"), tx(4, "100", 9, "Tabby")),
        )
    }

    @Test
    fun `rows a split already uses, hidden rows and rows of the other mode are left out`() {
        assertEquals(
            emptyList<Long>(),
            forInstallment(
                tx(7, "100", 0, "Tabby"), tx(8, "100", 0, "Tabby"), tx(9, "100", 0, "Tabby").copy(excludeFromStats = true),
                tx(12, "100", 0, "Tabby").copy(isDemo = true),
            ),
        )
        assertEquals(listOf(12L), forInstallment(tx(12, "100", 0, "Tabby").copy(isDemo = true), of = plan.copy(isDemo = true)))
    }

    @Test
    fun `a payment from the Tabby balance is in no account and is still offered`() {
        val receipt = tx(20, "100", 0, "Tabby").copy(
            historyOnly = true, sender = "Tabby", rawMessage = "We received your first payment of AED 100.00.",
        )
        assertEquals(listOf(20L), forInstallment(receipt))
        // Any other row set aside on purpose stays out.
        assertEquals(emptyList<Long>(), forInstallment(tx(21, "100", 0, "Tabby").copy(historyOnly = true)))
    }

    @Test
    fun `the provider's fee is allowed on its own payments only`() {
        assertEquals(listOf(30L), forInstallment(tx(30, "102.50", 0, "Tabby"), tx(31, "102.50", 0, "Glowhouse")))
        assertEquals(emptyList<Long>(), forInstallment(tx(32, "106", 0, "Tabby"), tx(33, "98", 0, "Tabby")))
    }

    @Test
    fun `a bill's learned payee is offered at any amount`() {
        val rent = bill().copy(payee = "Cedar Properties")
        assertEquals(listOf(1L), forBill(rent, tx(1, "4700", 1, "CEDAR PROPERTIES"), tx(2, "4700", 1, "Carrefour")))
    }
}
