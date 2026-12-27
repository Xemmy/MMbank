package com.xemmy.mmbank.domain.paylater

import com.xemmy.mmbank.domain.model.PayLaterInstallment
import com.xemmy.mmbank.domain.model.PayLaterPlan
import com.xemmy.mmbank.domain.model.Transaction
import com.xemmy.mmbank.domain.model.TransactionDirection
import com.xemmy.mmbank.domain.model.TransactionSource
import java.math.BigDecimal
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class PayLaterAutoMatchTest {
    private val dayMs = 24L * 60 * 60 * 1000
    private val due = 100 * dayMs
    private val plan = PayLaterPlan(
        id = 1, merchant = "Glowhouse", provider = "Tabby", totalAmount = BigDecimal("400"), currencyCode = "AED",
        installmentCount = 4, sourceTransactionId = 7, createdAt = 0,
    )
    private val installments = listOf(
        PayLaterInstallment(id = 10, planId = 1, number = 1, amount = BigDecimal("100.00"), dueDateMillis = due - 30 * dayMs, paidAtMillis = 1, paymentTransactionId = 7),
        PayLaterInstallment(id = 11, planId = 1, number = 2, amount = BigDecimal("100.00"), dueDateMillis = due),
        PayLaterInstallment(id = 12, planId = 1, number = 3, amount = BigDecimal("100.00"), dueDateMillis = due + 30 * dayMs),
    )

    private fun tx(amount: String = "100.00", at: Long = due + 2 * dayMs, merchant: String? = "Glowhouse", id: Long = 50) = Transaction(
        id = id, amount = BigDecimal(amount), currencyCode = "AED", direction = TransactionDirection.DEBIT,
        merchant = merchant, source = TransactionSource.SMS, timestampMillis = at,
    )

    @Test fun `a debit near the next installment's amount and date matches it`() {
        assertEquals(11L, PayLaterAutoMatch.match(listOf(plan), installments, tx())?.installment?.id)
    }

    @Test fun `an amount more than one percent off does not match`() {
        assertNull(PayLaterAutoMatch.match(listOf(plan), installments, tx(amount = "103.00")))
        assertNotNull(PayLaterAutoMatch.match(listOf(plan), installments, tx(amount = "100.90")))
    }

    @Test fun `Tabby's fee is allowed on a charge to Tabby, and the share itself wins`() {
        val withFee = tx(amount = "102.50", merchant = "Tabby")
        assertEquals(11L, PayLaterAutoMatch.match(listOf(plan), installments, withFee)?.installment?.id)
        assertNull(PayLaterAutoMatch.match(listOf(plan), installments, withFee.copy(merchant = "Glowhouse")))
        assertNull(PayLaterAutoMatch.match(listOf(plan), installments, tx(amount = "106.00", merchant = "Tabby")))

        // Both splits could take it: the one whose share it is, though its day is further off.
        val other = plan.copy(id = 2, merchant = "Noon", sourceTransactionId = 8)
        val exact = PayLaterInstallment(id = 20, planId = 2, number = 1, amount = BigDecimal("102.50"), dueDateMillis = due + 5 * dayMs)
        assertEquals(20L, PayLaterAutoMatch.match(listOf(plan, other), installments + exact, withFee)?.installment?.id)
    }

    @Test fun `a date more than a week from the due date does not match`() {
        assertNull(PayLaterAutoMatch.match(listOf(plan), installments, tx(at = due + 9 * dayMs)))
        assertNotNull(PayLaterAutoMatch.match(listOf(plan), installments, tx(at = due - 7 * dayMs)))
    }

    @Test fun `a different merchant does not match but the provider name does`() {
        assertNull(PayLaterAutoMatch.match(listOf(plan), installments, tx(merchant = "Carrefour")))
        assertNotNull(PayLaterAutoMatch.match(listOf(plan), installments, tx(merchant = "Tabby")))
    }

    // The paying card can be any bank's: its charge names Tabby in its own words, often with no
    // merchant the parser could read.
    private fun bankCharge(merchant: String?, raw: String, sender: String = "ADIB") =
        tx(merchant = merchant).copy(rawMessage = raw, sender = sender)

    @Test fun `a bank charge that only names Tabby in its text matches the next installment`() {
        val adib = bankCharge(null, "Trx. of AED100.00 on your card ending *392 at Tabby, 8001234 UAE is Approved.")
        assertEquals(11L, PayLaterAutoMatch.match(listOf(plan), installments, adib)?.installment?.id)
        val enbd = bankCharge("TABBY FZ LLC", "Purchase of AED 100.00 at TABBY FZ LLC", sender = "ENBD")
        assertEquals(11L, PayLaterAutoMatch.match(listOf(plan), installments, enbd)?.installment?.id)
    }

    @Test fun `a nameless charge that does not mention Tabby does not match`() {
        assertNull(PayLaterAutoMatch.match(listOf(plan), installments, bankCharge(null, "Trx. of AED100.00 on your card ending *392 is Approved.")))
        assertNull(PayLaterAutoMatch.match(listOf(plan), installments, bankCharge(null, "AED 100.00 with Tabby Card ••7316")))
    }

    @Test fun `the plan's own source charge and an already linked charge never match`() {
        assertNull(PayLaterAutoMatch.match(listOf(plan), installments, tx(id = 7)))
        val linked = installments.map { if (it.id == 11L) it.copy(paymentTransactionId = 50) else it }
        assertNull(PayLaterAutoMatch.match(listOf(plan), linked, tx(id = 50)))
    }

    @Test fun `a fully paid plan has nothing to match`() {
        val paid = installments.map { it.copy(paidAtMillis = 1) }
        assertNull(PayLaterAutoMatch.match(listOf(plan), paid, tx()))
    }

    @Test fun `a payment whose SMS never came does not stop the ones after it`() {
        // Installment 2's message was missed; installment 3's charge is 3's, not nothing.
        val third = tx(at = due + 30 * dayMs)
        assertEquals(12L, PayLaterAutoMatch.match(listOf(plan), installments, third)?.installment?.id)
        // While 2 is still the one that is due, it is 2 that is paid.
        assertEquals(11L, PayLaterAutoMatch.match(listOf(plan), installments, tx(at = due))?.installment?.id)
    }

    @Test fun `weekly payments that both fit the date are paid in order`() {
        val weekly = installments.map { if (it.id == 12L) it.copy(dueDateMillis = due + 7 * dayMs) else it }
        assertEquals(11L, PayLaterAutoMatch.match(listOf(plan), weekly, tx(at = due + 5 * dayMs))?.installment?.id)
    }

    /** What "Pay" writes: a typed row carrying the feature's label. */
    private val byHand = tx(at = due, id = 40).copy(source = TransactionSource.MANUAL, matchedRuleName = PayLaterPayment.LABEL)
    private val paidByHand = installments.map { if (it.id == 11L) it.copy(paidAtMillis = due, paymentTransactionId = 40) else it }

    private fun recorded(row: Transaction, message: Transaction, all: List<PayLaterInstallment> = paidByHand) =
        PayLaterAutoMatch.matchRecorded(listOf(plan), all, mapOf(row.id to row), message)?.installment?.id

    @Test fun `the bank's message for a payment recorded by hand takes its place`() {
        assertEquals(11L, recorded(byHand, tx(at = due + 2 * dayMs)))
        assertEquals(11L, recorded(byHand, tx(at = due - dayMs, merchant = "Tabby")))
    }

    @Test fun `a message that is not that payment replaces nothing`() {
        assertNull("days later", recorded(byHand, tx(at = due + 4 * dayMs)))
        assertNull("another amount", recorded(byHand, tx(amount = "120.00", at = due)))
        assertNull("another shop", recorded(byHand, tx(at = due, merchant = "Carrefour")))
        assertNull("the row itself", recorded(byHand, tx(at = due, id = 40)))
    }

    @Test fun `only a row Pay recorded is replaced, never a captured or typed one`() {
        assertNull(recorded(byHand.copy(source = TransactionSource.SMS), tx(at = due)))
        assertNull(recorded(byHand.copy(matchedRuleName = null), tx(at = due)))
        assertNull(PayLaterAutoMatch.matchRecorded(listOf(plan), paidByHand, emptyMap(), tx(at = due)))
    }

    @Test fun `the bank's message belongs to a payment that was only marked paid`() {
        val marked = installments.map { if (it.id == 11L) it.copy(paidAtMillis = due + dayMs) else it }
        assertEquals(11L, PayLaterAutoMatch.matchRecorded(listOf(plan), marked, emptyMap(), tx(merchant = "Tabby"))?.installment?.id)
        // The same shop and money, but nothing says it was the split: it can be another purchase.
        assertNull(PayLaterAutoMatch.matchRecorded(listOf(plan), marked, emptyMap(), tx(merchant = "Glowhouse")))
        assertNull(PayLaterAutoMatch.matchRecorded(listOf(plan), marked, emptyMap(), tx(merchant = "Tabby", at = due + 6 * dayMs)))
    }
}
