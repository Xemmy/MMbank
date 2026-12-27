package com.xemmy.mmbank.domain.paylater

import com.xemmy.mmbank.domain.model.PayLaterCadence
import com.xemmy.mmbank.domain.model.PayLaterInstallment
import com.xemmy.mmbank.domain.model.PayLaterPlan
import com.xemmy.mmbank.domain.model.Transaction
import com.xemmy.mmbank.domain.model.TransactionDirection
import com.xemmy.mmbank.domain.parser.BuiltInRules
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.Instant
import java.time.ZoneId
import kotlin.math.abs

/**
 * Finds Tabby split-in-N checkouts in the ledger that have no Pay Later plan yet, for the
 * "Tabby split found -> Review" prompt. Pure; nothing is created until the user confirms
 * (see [TabbySplitPlan]).
 *
 * One checkout leaves up to three rows: Tabby's purchase ("Your AED 936.00 purchase at Homely is
 * confirmed", the full price), the paying card's charge for each installment (any bank: found by
 * [PayLaterProviders.providerOf]) and Tabby's receipt for it ("We received your first payment of
 * AED 234.00"). Rows captured before 0.142.0 hold that receipt as a +credit; it is evidence of the
 * payment when the card's charge is missing, and a duplicate to remove when it is there.
 *
 * The whole history is searched, so earlier splits are found too. Installment k (1-based) is due k-1
 * months after the purchase, on the same day; each charge belongs to one installment of one split.
 *
 * A split made before 0.203.7 can count a purchase twice: the price (at its full amount, or as "one
 * payment" when split by hand) and a payment with Tabby's fee on it that was never matched. Such a
 * checkout is offered again, and the reviewed split replaces the old one. What the old split had already linked stays on the same installment.
 */
object TabbySplitDetector {

    const val DEFAULT_COUNT = 4
    const val MIN_COUNT = 2
    const val MAX_COUNT = 12

    private const val HOUR = 60L * 60 * 1000
    private const val DAY = 24 * HOUR

    /** The first payment is taken at checkout: its charge lands within a day of the purchase. */
    const val FIRST_PAYMENT_WINDOW_MILLIS = DAY

    /** Later installments: the same window [PayLaterAutoMatch] uses around a due date. */
    const val INSTALLMENT_WINDOW_MILLIS = 7 * DAY

    /** A receipt and the charge it confirms arrive together. */
    const val RECEIPT_WINDOW_MILLIS = DAY

    /** A plan whose first installment is this close to a purchase of the same total already covers it. */
    private const val COVERED_WINDOW_MILLIS = 2 * DAY

    /** What was found for one checkout, for one installment count. */
    data class Match(
        /** The row that paid installment k, at index k-1; null where none was captured. */
        val payments: List<Transaction?>,
        /** Receipts that repeat a payment already in [payments]; removed when the plan is created. */
        val duplicateReceipts: List<Transaction>,
    ) {
        val foundCount: Int get() = payments.count { it != null }

        /** Pre-0.142 receipts stored as +credits that stand in for a missing charge (turned into the debit). */
        val legacyReceiptPayments: List<Transaction>
            get() = payments.filterNotNull().filter { it.direction == TransactionDirection.CREDIT }
    }

    data class Candidate(
        val purchase: Transaction,
        /** The shop ("Homely"): the row's merchant, else the name in Tabby's text. */
        val merchant: String,
        val provider: String,
        /** Installments, from the first payment's share of the total; [DEFAULT_COUNT] when none was seen. */
        val count: Int,
        val match: Match,
        /** Rows this checkout may claim, for re-matching with another count ([matchFor]). */
        val evidence: List<Transaction>,
        /** The split this one replaces, because it counts the purchase twice; null for a new split. */
        val replacesPlanId: Long? = null,
        /** The payment rows of the split being replaced. */
        val replacedPaymentIds: List<Long> = emptyList(),
        /** When each installment of the split being replaced was marked paid, by its number. */
        val replacedPaidAt: Map<Int, Long> = emptyMap(),
    )

    /** Every checkout to review, newest first: with no split yet, or counted twice by its split. */
    fun find(
        transactions: List<Transaction>,
        plans: List<PayLaterPlan>,
        installments: List<PayLaterInstallment>,
        dismissedIds: Set<Long>,
        zone: ZoneId = ZoneId.systemDefault(),
    ): List<Candidate> {
        val linkedIds = installments.mapNotNull { it.paymentTransactionId }.toSet() +
            plans.mapNotNull { it.sourceTransactionId }
        val replaceable = plans
            .filter { it.payToAccountId == null && it.sourceTransactionId != null }
            .associateBy { it.sourceTransactionId!! }
        val purchases = transactions
            .filter { isPurchase(it) && it.id != 0L && it.id !in dismissedIds && (it.id !in linkedIds || it.id in replaceable) }
            .filterNot { it.id !in replaceable && covered(it, plans, installments) }
            .sortedBy { it.timestampMillis }
        val purchaseIds = purchases.map { it.id }.toSet()
        val pool = transactions.filter { isEvidence(it) && it.id !in linkedIds && it.id !in purchaseIds }

        // Purchases nobody has split claim their payments first, oldest first (a checkout claims its
        // charges before a later one can); a split that may count twice then gets what is left.
        val used = mutableSetOf<Long>()
        val found = purchases.sortedBy { it.id in replaceable }.mapNotNull { purchase ->
            val old = replaceable[purchase.id]
            val oldRows = old?.let { plan -> installments.filter { it.planId == plan.id } }.orEmpty()
            // The purchase's own row is never one of its payments, even where a split made it one.
            val oldIds = oldRows.mapNotNull { it.paymentTransactionId }.filter { it != purchase.id }
            val oldPayments = if (oldIds.isEmpty()) emptyList() else transactions.filter { it.id in oldIds }
            val evidence = (pool + oldPayments).filter { it.id !in used && inSpan(purchase, it) }
            val count = old?.installmentCount ?: detectCount(purchase, evidence)
            val linked = oldRows.mapNotNull { row ->
                oldPayments.firstOrNull { it.id == row.paymentTransactionId }?.let { (row.number - 1) to it }
            }.toMap()
            val match = assign(purchase, count, evidence, zone, linked)
            // An old split is replaced only when a payment it missed is counted on top of the price.
            val doubled = (match.payments.filterNotNull() + match.duplicateReceipts)
                .any { it.id !in oldIds && !it.excludeFromStats }
            if (old != null && (!doubled || purchase.excludeFromStats)) return@mapNotNull null
            used += match.payments.mapNotNull { it?.id }
            used += match.duplicateReceipts.map { it.id }
            Candidate(
                purchase = purchase,
                merchant = merchantOf(purchase),
                provider = PayLaterProviders.TABBY,
                count = count,
                match = match,
                evidence = evidence,
                replacesPlanId = old?.id,
                replacedPaymentIds = oldIds,
                replacedPaidAt = oldRows.mapNotNull { row -> row.paidAtMillis?.let { row.number to it } }.toMap(),
            )
        }
        return found.sortedByDescending { it.purchase.timestampMillis }
    }

    /** The payments of [candidate] for [count] installments (the user changed the detected count). */
    fun matchFor(candidate: Candidate, count: Int, zone: ZoneId = ZoneId.systemDefault()): Match =
        if (count == candidate.count) candidate.match else assign(candidate.purchase, count, candidate.evidence, zone)

    /** Tabby's checkout message: the 0.142 rule, or (rows captured earlier) its wording. */
    fun isPurchase(tx: Transaction): Boolean =
        tx.direction == TransactionDirection.DEBIT && !tx.isDemo &&
            (tx.matchedRuleName == BuiltInRules.PAY_LATER_PURCHASE_RULE ||
                PayLaterProviders.isSplitPurchase(tx.rawMessage, tx.sender))

    /** The row's name, unless it is only the provider's: then the shop Tabby's text names. */
    private fun merchantOf(purchase: Transaction): String =
        purchase.merchant?.trim()?.takeIf { it.isNotEmpty() && PayLaterProviders.providerOf(it, null, null) == null }
            ?: PayLaterProviders.splitPurchaseMerchant(purchase.rawMessage)
            ?: PayLaterProviders.TABBY

    /** A charge that paid Tabby, or Tabby's receipt for one (either direction: old receipts are credits). */
    private fun isEvidence(tx: Transaction): Boolean {
        if (tx.isDemo || tx.linkedTransactionId != null) return false
        return when (tx.direction) {
            TransactionDirection.DEBIT -> PayLaterProviders.providerOf(tx.merchant, tx.rawMessage, tx.sender) != null
            TransactionDirection.CREDIT -> isReceipt(tx)
        }
    }

    private fun isReceipt(tx: Transaction): Boolean = PayLaterProviders.isReceipt(tx.rawMessage, tx.sender)

    private fun inSpan(purchase: Transaction, tx: Transaction): Boolean {
        val from = purchase.timestampMillis - FIRST_PAYMENT_WINDOW_MILLIS
        val to = purchase.timestampMillis + (MAX_COUNT * 31L) * DAY + INSTALLMENT_WINDOW_MILLIS
        return tx.timestampMillis in from..to && tx.currencyCode.equals(purchase.currencyCode, ignoreCase = true)
    }

    /** A plan of the same total whose first installment falls on the purchase day already splits it. */
    private fun covered(purchase: Transaction, plans: List<PayLaterPlan>, installments: List<PayLaterInstallment>): Boolean =
        plans.any { plan ->
            if (!plan.currencyCode.equals(purchase.currencyCode, ignoreCase = true)) return@any false
            if (!near(plan.totalAmount, purchase.amount)) return@any false
            val first = installments.filter { it.planId == plan.id }.minByOrNull { it.number } ?: return@any false
            abs(first.dueDateMillis - purchase.timestampMillis) <= COVERED_WINDOW_MILLIS
        }

    /** The count the first payment implies (234 of 936 -> 4), else [DEFAULT_COUNT]. */
    private fun detectCount(purchase: Transaction, evidence: List<Transaction>): Int =
        evidence
            .filter { abs(it.timestampMillis - purchase.timestampMillis) <= FIRST_PAYMENT_WINDOW_MILLIS }
            .sortedWith(preference(purchase.timestampMillis))
            .firstNotNullOfOrNull { countImplied(purchase.amount, it.amount) }
            ?: DEFAULT_COUNT

    internal fun countImplied(total: BigDecimal, part: BigDecimal): Int? {
        if (part.signum() <= 0 || part >= total) return null
        val k = total.divide(part, 0, RoundingMode.HALF_UP).toInt()
        // With the provider's fee on each payment the division can come out one short.
        return listOf(k, k + 1).firstOrNull {
            it in MIN_COUNT..MAX_COUNT && PayLaterAmounts.fits(part.multiply(BigDecimal(it)), total, fromProvider = true)
        }
    }

    /** The payments for [count] installments; [linked] holds the rows already on an installment. */
    private fun assign(
        purchase: Transaction,
        count: Int,
        evidence: List<Transaction>,
        zone: ZoneId,
        linked: Map<Int, Transaction> = emptyMap(),
    ): Match {
        val firstDay = Instant.ofEpochMilli(purchase.timestampMillis).atZone(zone).toLocalDate()
        val amounts = PayLaterSchedule.splitAmounts(purchase.amount, count, purchase.currencyCode)
        val taken = linked.values.map { it.id }.toMutableSet()
        val duplicates = mutableListOf<Transaction>()
        val payments = (0 until count).map { i ->
            // The first payment is taken at checkout; later ones on the same day of later months.
            val (anchor, window) = if (i == 0) {
                purchase.timestampMillis to FIRST_PAYMENT_WINDOW_MILLIS
            } else {
                PayLaterSchedule.millisOf(PayLaterSchedule.dueDate(firstDay, PayLaterCadence.MONTHLY, i), zone) to
                    INSTALLMENT_WINDOW_MILLIS
            }
            val payment = linked[i] ?: evidence
                .filter { it.id !in taken && pays(it, amounts[i]) && abs(it.timestampMillis - anchor) <= window }
                .sortedWith(compareBy<Transaction> { PayLaterAmounts.rank(it.amount, amounts[i]) }.then(preference(anchor)))
                .firstOrNull()
            if (payment != null) {
                taken += payment.id
                // Tabby's receipt for the same payment, captured as its own row.
                evidence
                    .filter { it.id !in taken && isReceipt(it) && near(it.amount, payment.amount) }
                    .filter { abs(it.timestampMillis - payment.timestampMillis) <= RECEIPT_WINDOW_MILLIS }
                    .forEach { taken += it.id; duplicates += it }
            }
            payment
        }
        return Match(payments, duplicates)
    }

    /** The card's own charge before Tabby's receipt (it carries the account), then the nearest in time. */
    private fun preference(anchor: Long): Comparator<Transaction> =
        compareBy<Transaction> { if (isReceipt(it)) 1 else 0 }
            .thenBy { if (it.accountId == null) 1 else 0 }
            .thenBy { abs(it.timestampMillis - anchor) }

    /** Whether [tx] is a payment of [share], a provider's fee allowed on its own message or charge. */
    private fun pays(tx: Transaction, share: BigDecimal): Boolean = PayLaterAmounts.fits(
        tx.amount, share,
        fromProvider = isReceipt(tx) || PayLaterProviders.providerOf(tx.merchant, tx.rawMessage, tx.sender) != null,
    )

    /** The same amount: a total, or the receipt and the charge of one payment. */
    private fun near(a: BigDecimal, b: BigDecimal): Boolean = PayLaterAmounts.fits(a, b, fromProvider = false)
}
