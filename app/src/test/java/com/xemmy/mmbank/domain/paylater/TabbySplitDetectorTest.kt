package com.xemmy.mmbank.domain.paylater

import com.xemmy.mmbank.domain.model.PayLaterInstallment
import com.xemmy.mmbank.domain.model.PayLaterPlan
import com.xemmy.mmbank.domain.model.Transaction
import com.xemmy.mmbank.domain.model.TransactionDirection
import com.xemmy.mmbank.domain.model.TransactionDirection.CREDIT
import com.xemmy.mmbank.domain.model.TransactionDirection.DEBIT
import com.xemmy.mmbank.domain.model.TransactionSource
import com.xemmy.mmbank.domain.parser.BuiltInRules
import java.math.BigDecimal
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Fixtures mirror the user's screenshot of one Tabby split-in-4 checkout (26 Nov 2026). */
class TabbySplitDetectorTest {

    private val zone = ZoneId.of("Asia/Dubai")

    private fun at(y: Int, m: Int, d: Int, h: Int = 13, min: Int = 26): Long =
        LocalDateTime.of(y, m, d, h, min).atZone(zone).toInstant().toEpochMilli()

    private fun tx(
        id: Long,
        amount: String,
        direction: TransactionDirection,
        at: Long,
        merchant: String? = null,
        sender: String? = null,
        raw: String? = null,
        accountId: Long? = null,
        rule: String? = null,
    ) = Transaction(
        id = id, accountId = accountId, amount = BigDecimal(amount), currencyCode = "AED", direction = direction,
        merchant = merchant, source = TransactionSource.SMS, sender = sender, rawMessage = raw, matchedRuleName = rule,
        timestampMillis = at,
    )

    private fun checkout(id: Long, amount: String, shop: String, at: Long, rule: String = "builtin.en.debit.af.cur-amt") =
        tx(id, amount, DEBIT, at, sender = "Tabby", rule = rule,
            raw = "Your AED $amount purchase at $shop is confirmed. To pay as low as 77.00/month, extend your payment plan in the app")

    private fun oldReceipt(id: Long, amount: String, at: Long, which: String = "first") =
        tx(id, amount, CREDIT, at, sender = "Tabby", rule = "builtin.en.debit.cur-amt",
            raw = "We received your $which payment of AED $amount. To pay ahead, open the Tabby app.")

    private fun adibCharge(id: Long, amount: String, at: Long) =
        tx(id, amount, DEBIT, at, sender = "ADIB", accountId = 5, rule = "builtin.en.debit.transaction",
            raw = "Trx. of AED$amount on your card ending *392 at Tabby, 8001234 UAE is Approved.")

    // The three rows of the screenshot, as captured before 0.142.
    private val purchase = checkout(1, "936.00", "Homely", at(2026, 11, 26))
    private val receipt = oldReceipt(2, "234.00", at(2026, 11, 26))
    private val charge = adibCharge(3, "234.00", at(2026, 11, 26))

    private fun find(
        rows: List<Transaction>,
        plans: List<PayLaterPlan> = emptyList(),
        installments: List<PayLaterInstallment> = emptyList(),
        dismissed: Set<Long> = emptySet(),
    ) = TabbySplitDetector.find(rows, plans, installments, dismissed, zone)

    @Test fun `the screenshot's three rows are one split of 4 paid from the card`() {
        val found = find(listOf(purchase, receipt, charge)).single()
        assertEquals(1L, found.purchase.id)
        assertEquals("Homely", found.merchant)
        assertEquals("Tabby", found.provider)
        assertEquals(4, found.count)
        assertEquals(listOf(3L, null, null, null), found.match.payments.map { it?.id })
        assertEquals(listOf(2L), found.match.duplicateReceipts.map { it.id })
        assertTrue(found.match.legacyReceiptPayments.isEmpty())
    }

    @Test fun `an earlier split paid from two banks gets every payment, and its receipts`() {
        val p = checkout(10, "600.00", "Noon", at(2026, 8, 10, 10, 0), rule = BuiltInRules.PAY_LATER_PURCHASE_RULE)
            .copy(merchant = "Noon")
        val rows = listOf(
            p,
            tx(11, "150.00", DEBIT, at(2026, 8, 10, 10, 1), merchant = "TABBY FZ LLC", sender = "ENBD", accountId = 7),
            oldReceipt(12, "150.00", at(2026, 8, 10, 10, 1)),
            adibCharge(13, "150.00", at(2026, 9, 10, 9, 0)),
            oldReceipt(14, "150.00", at(2026, 9, 10, 9, 0), which = "second"),
            tx(15, "150.00", DEBIT, at(2026, 10, 11, 8, 0), merchant = "Tabby", sender = "ENBD", accountId = 7),
            oldReceipt(16, "150.00", at(2026, 10, 11, 8, 0), which = "third"),
            // November: only Tabby's receipt was captured, as a +credit.
            oldReceipt(17, "150.00", at(2026, 11, 10, 9, 0), which = "fourth"),
        )
        val found = find(rows).single()
        assertEquals("Noon", found.merchant)
        assertEquals(4, found.count)
        assertEquals(listOf(11L, 13L, 15L, 17L), found.match.payments.map { it?.id })
        assertEquals(listOf(12L, 14L, 16L), found.match.duplicateReceipts.map { it.id })
        assertEquals(listOf(17L), found.match.legacyReceiptPayments.map { it.id })
        assertEquals(4, found.match.foundCount)
    }

    @Test fun `two equal splits a week apart never share a charge`() {
        val a = checkout(20, "400.00", "Amazon", at(2026, 10, 1))
        val b = checkout(30, "400.00", "Namshi", at(2026, 10, 8))
        val rows = listOf(
            a, b,
            adibCharge(21, "100.00", at(2026, 10, 1)),
            adibCharge(31, "100.00", at(2026, 10, 8)),
            adibCharge(22, "100.00", at(2026, 11, 1)),
            adibCharge(32, "100.00", at(2026, 11, 8)),
        )
        val found = find(rows).associateBy { it.purchase.id }
        assertEquals(listOf(21L, 22L, null, null), found.getValue(20).match.payments.map { it?.id })
        assertEquals(listOf(31L, 32L, null, null), found.getValue(30).match.payments.map { it?.id })
        // Newest first.
        assertEquals(listOf(30L, 20L), find(rows).map { it.purchase.id })
    }

    private fun dayStart(millis: Long): Long =
        java.time.Instant.ofEpochMilli(millis).atZone(zone).toLocalDate().atStartOfDay(zone).toInstant().toEpochMilli()

    /** A split that counts the full price: payment 1 marked paid, with the row it was linked to if any. */
    private fun fullPrice(of: Transaction, count: Int, linked: Long? = null): Pair<PayLaterPlan, List<PayLaterInstallment>> {
        val planId = of.id + 100
        val plan = PayLaterPlan(id = planId, merchant = "Homely", totalAmount = of.amount, currencyCode = "AED",
            installmentCount = count, sourceTransactionId = of.id, createdAt = 0)
        val first = java.time.Instant.ofEpochMilli(of.timestampMillis).atZone(zone).toLocalDate()
        val share = PayLaterSchedule.splitAmounts(of.amount, count, "AED")
        return plan to (0 until count).map { i ->
            PayLaterInstallment(id = planId * 10 + i, planId = planId, number = i + 1, amount = share[i],
                dueDateMillis = first.plusMonths(i.toLong()).atStartOfDay(zone).toInstant().toEpochMilli(),
                paidAtMillis = of.timestampMillis.takeIf { i == 0 }, paymentTransactionId = linked.takeIf { i == 0 })
        }
    }

    private fun findWith(rows: List<Transaction>, split: Pair<PayLaterPlan, List<PayLaterInstallment>>) =
        find(rows, plans = listOf(split.first), installments = split.second)

    @Test fun `a purchase whose split already counts it once is not offered again`() {
        val split = fullPrice(purchase, 4, linked = 3)
        assertTrue(findWith(listOf(purchase, charge.copy(excludeFromStats = true)), split).isEmpty())

        // Split by hand from the card's 234 (one payment of 4): same total, first installment that day.
        val handMade = split.first.copy(id = 2, sourceTransactionId = 3, sourceIsInstallment = true)
        val first = PayLaterInstallment(id = 9, planId = 2, number = 1, amount = BigDecimal("234.00"),
            dueDateMillis = dayStart(at(2026, 11, 26)), paidAtMillis = at(2026, 11, 26), paymentTransactionId = 3)
        assertTrue(find(listOf(purchase, receipt, charge), plans = listOf(handMade), installments = listOf(first)).isEmpty())
    }

    @Test fun `a split that counts the price and a payment as well is offered again`() {
        val split = fullPrice(purchase, 4)
        val found = findWith(listOf(purchase, charge), split).single()
        assertEquals(split.first.id, found.replacesPlanId)
        assertEquals(listOf(3L, null, null, null), found.match.payments.map { it?.id })
        assertTrue(found.replacedPaymentIds.isEmpty())
        assertEquals(mapOf(1 to purchase.timestampMillis), found.replacedPaidAt)

        // With the price set aside nothing is counted twice, and "not a split" still silences it.
        assertTrue(findWith(listOf(purchase.copy(excludeFromStats = true), charge), split).isEmpty())
        assertTrue(find(listOf(purchase, charge), listOf(split.first), split.second, dismissed = setOf(1L)).isEmpty())
    }

    @Test fun `a purchase split by hand as one payment of several is offered again too`() {
        // The price counted as payment 1 of 4, and Tabby's charge counted beside it.
        val byHand = fullPrice(purchase, 4, linked = 1).let { (plan, rows) ->
            plan.copy(sourceIsInstallment = true, totalAmount = BigDecimal("3696.00")) to rows
        }
        val found = findWith(listOf(purchase, charge), byHand).single()
        assertEquals(byHand.first.id, found.replacesPlanId)
        assertEquals(listOf(3L, null, null, null), found.match.payments.map { it?.id })
        assertTrue(found.replacedPaymentIds.isEmpty())
        // A split that already hides the price is left alone.
        assertTrue(findWith(listOf(purchase.copy(excludeFromStats = true), charge), byHand).isEmpty())
    }

    @Test fun `a split keeps what it had linked and only looks for what it missed`() {
        val split = fullPrice(purchase, 4, linked = 3)
        val linked = charge.copy(excludeFromStats = true, timestampMillis = at(2026, 11, 26, 18, 0))
        // Another payment of the same amount, nearer the checkout than the one already linked.
        val lookAlike = adibCharge(51, "234.00", at(2026, 11, 26, 13, 27))
        assertTrue(findWith(listOf(purchase, linked, lookAlike), split).isEmpty())

        // The second payment came with a fee on it and was never matched: it is counted on top.
        val second = adibCharge(50, "235.00", at(2026, 12, 26))
        val found = findWith(listOf(purchase, linked, lookAlike, second), split).single()
        assertEquals(listOf(3L, 50L, null, null), found.match.payments.map { it?.id })
        assertEquals(listOf(3L), found.replacedPaymentIds)
    }

    @Test fun `a fee on the first payment still gives a three-part split`() {
        val p = checkout(60, "90.00", "Blue Harbour Home Trading L.L.C - Branch", at(2026, 11, 26))
        val paid = tx(61, "30.60", DEBIT, at(2026, 11, 26, 13, 27), merchant = "Tabby", sender = "Tabby",
            raw = "We received your first payment of AED 30.60. Tap to see more places to shop with Tabby.")
        val found = find(listOf(p, paid)).single()
        assertEquals(3, found.count)
        assertEquals("Blue Harbour Home Trading L.L.C - Branch", found.merchant)
        assertEquals(listOf(61L, null, null), found.match.payments.map { it?.id })
        assertNull(found.replacesPlanId)

        // The same after the quick split, which counted the price and left the payment counted too.
        val again = findWith(listOf(p, paid), fullPrice(p, 3)).single()
        assertEquals(3, again.count)
        assertEquals(listOf(61L, null, null), again.match.payments.map { it?.id })
    }

    @Test fun `a purchase with no split claims its payment before an old split does`() {
        val old = checkout(70, "936.00", "Noon", at(2026, 11, 1))
        val new = checkout(71, "936.00", "Namshi", at(2026, 11, 30))
        val paid = adibCharge(72, "234.00", at(2026, 11, 30))
        // The old split's second payment is due on 1 December, within a week of this one.
        val found = findWith(listOf(old, new, paid), fullPrice(old, 4)).single()
        assertEquals(71L, found.purchase.id)
        assertEquals(72L, found.match.payments.first()?.id)
    }

    @Test fun `not a split is never offered again`() {
        assertTrue(find(listOf(purchase, receipt, charge), dismissed = setOf(1L)).isEmpty())
    }

    @Test fun `with no payment seen yet the split defaults to 4 open payments`() {
        val found = find(listOf(purchase)).single()
        assertEquals(4, found.count)
        assertTrue(found.match.payments.all { it == null })
    }

    @Test fun `a Tabby charge that is not a share of the total is not its payment`() {
        val other = adibCharge(40, "250.00", at(2026, 11, 26, 14, 0))
        val found = find(listOf(purchase, other)).single()
        assertEquals(4, found.count)
        assertNull(found.match.payments.first())
    }

    @Test fun `the count follows the first payment's share`() {
        assertEquals(4, TabbySplitDetector.countImplied(BigDecimal("936.00"), BigDecimal("234.00")))
        assertEquals(3, TabbySplitDetector.countImplied(BigDecimal("702.00"), BigDecimal("234.00")))
        assertEquals(4, TabbySplitDetector.countImplied(BigDecimal("2318.44"), BigDecimal("579.61")))
        assertNull(TabbySplitDetector.countImplied(BigDecimal("936.00"), BigDecimal("250.00")))
        assertNull(TabbySplitDetector.countImplied(BigDecimal("936.00"), BigDecimal("936.00")))
        // Tabby's fee on each payment: a little over a third, a quarter or a twelfth of the price.
        assertEquals(3, TabbySplitDetector.countImplied(BigDecimal("90.00"), BigDecimal("30.60")))
        assertEquals(4, TabbySplitDetector.countImplied(BigDecimal("400.00"), BigDecimal("104.00")))
        assertEquals(12, TabbySplitDetector.countImplied(BigDecimal("1200.00"), BigDecimal("104.00")))
    }

    @Test fun `changing the count re-matches the payments`() {
        val found = find(listOf(purchase, receipt, charge)).single()
        // 936 in 2 is 462 a payment: the 234 charge is not one of them.
        assertTrue(TabbySplitDetector.matchFor(found, 2, zone).payments.all { it == null })
        assertEquals(3L, TabbySplitDetector.matchFor(found, 4, zone).payments.first()?.id)
    }
}
