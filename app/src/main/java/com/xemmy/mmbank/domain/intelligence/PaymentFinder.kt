package com.xemmy.mmbank.domain.intelligence

import com.xemmy.mmbank.domain.model.Bill
import com.xemmy.mmbank.domain.model.PayLaterInstallment
import com.xemmy.mmbank.domain.model.PayLaterPlan
import com.xemmy.mmbank.domain.model.Transaction
import com.xemmy.mmbank.domain.model.TransactionDirection
import com.xemmy.mmbank.domain.model.TransactionKind
import com.xemmy.mmbank.domain.parser.MerchantNormalizer
import com.xemmy.mmbank.domain.paylater.PayLaterAmounts
import com.xemmy.mmbank.domain.paylater.PayLaterProviders
import kotlin.math.abs

/**
 * "Was it one of these?": when the user says a bill or a Pay Later payment is paid, the payments already
 * in the ledger that could be it. Offering them is what keeps "Paid" from recording the same money twice.
 * It only suggests; the user picks. Pure and JVM-testable.
 */
object PaymentFinder {

    /** A short list to choose from, not a search. */
    const val MAX_CANDIDATES = 4

    private const val DAY_MILLIS = 24L * 60 * 60 * 1000
    private const val AMOUNT_TOLERANCE = 0.01

    /** How long before its due date a bill can already have been paid; shorter cycles use half of theirs. */
    private const val BILL_EARLY_DAYS = 20L

    /** A split's payments are taken on their day or close to it. */
    private const val PAY_LATER_EARLY_DAYS = 7L

    /** The recorded payments [bill] could have been paid with; [allBills] keeps another bill's payment out. */
    fun forBill(bill: Bill, allBills: List<Bill>, ledger: List<Transaction>, nowMillis: Long): List<Transaction> {
        val from = windowStart(bill.nextDueDateMillis, nowMillis, billEarlyDays(bill))
        val since = bill.lastPaidMillis
        val others = allBills.filter { it.id != bill.id && it.lastPaidMillis != null }
        val biller = bill.providerKey ?: BillDetector.providerKey(bill.name)
        val payee = key(bill.name)
        return ledger.asSequence()
            .filter { isPlainPayment(it, bill.currencyCode) && it.isDemo == bill.isDemo }
            .filter { it.kind == TransactionKind.SPEND || it.kind == TransactionKind.TRANSFER }
            .filter { it.timestampMillis in from..nowMillis && (since == null || it.timestampMillis > since) }
            .filterNot { tx -> others.any { it.lastPaidMillis == tx.timestampMillis && sameBiller(it, tx) } }
            .mapNotNull { tx ->
                val line = BillDetector.lineOf(tx)
                val itsBiller = biller != null && BillDetector.providerKey(tx.merchant) == biller
                // The same company, but the message names the user's other line.
                if (itsBiller && line != null && bill.accountRef != null && line != bill.accountRef) return@mapNotNull null
                val samePayee = itsBiller || BillPayee.isPaidTo(bill, tx.merchant) || (payee.isNotEmpty() && payee == key(tx.merchant))
                candidate(tx, samePayee, bill.amount.toDouble(), bill.nextDueDateMillis).takeIf { samePayee || it.sameAmount }
            }
            .best()
    }

    /** The recorded payments that could be [installment] of [plan]; rows already used by any plan are out. */
    fun forInstallment(
        plan: PayLaterPlan,
        installment: PayLaterInstallment,
        plans: List<PayLaterPlan>,
        installments: List<PayLaterInstallment>,
        ledger: List<Transaction>,
        nowMillis: Long,
    ): List<Transaction> {
        val used = (installments.mapNotNull { it.paymentTransactionId } + plans.mapNotNull { it.sourceTransactionId }).toSet()
        val from = windowStart(installment.dueDateMillis, nowMillis, PAY_LATER_EARLY_DAYS)
        val names = setOf(key(plan.provider), key(plan.merchant)) - ""
        return ledger.asSequence()
            // A payment from the provider's own balance is in no account, and can still be this one.
            .filter {
                isPlainPayment(if (PayLaterProviders.isReceipt(it.rawMessage, it.sender)) it.copy(historyOnly = false) else it, plan.currencyCode) &&
                    it.isDemo == plan.isDemo && it.id !in used
            }
            .filter { it.kind == TransactionKind.SPEND && !it.excludeFromStats }
            .filter { it.timestampMillis in from..nowMillis }
            .map { tx ->
                val provider = PayLaterProviders.providerOf(tx.merchant, tx.rawMessage, tx.sender)
                val samePayee = key(tx.merchant) in names || (provider != null && key(provider) in names)
                val fits = PayLaterAmounts.fits(tx.amount, installment.amount, fromProvider = provider != null && key(provider) in names)
                candidate(tx, samePayee, installment.amount.toDouble(), installment.dueDateMillis, fits)
            }
            // Each payment's amount is fixed, so another amount is another payment even at the same payee.
            .filter { it.sameAmount }
            .best()
    }

    private class Candidate(val tx: Transaction, val samePayee: Boolean, val sameAmount: Boolean, val fromDue: Long)

    private fun candidate(tx: Transaction, samePayee: Boolean, expected: Double, due: Long, sameAmount: Boolean? = null): Candidate {
        val off = if (expected > 0.0) abs(tx.amount.toDouble() - expected) / expected else Double.MAX_VALUE
        return Candidate(tx, samePayee, sameAmount ?: (off <= AMOUNT_TOLERANCE), abs(tx.timestampMillis - due))
    }

    /** Same payee first, then the expected amount, then the closest to the due date. */
    private fun Sequence<Candidate>.best(): List<Transaction> =
        sortedWith(compareBy<Candidate> { !it.samePayee }.thenBy { !it.sameAmount }.thenBy { it.fromDue })
            .take(MAX_CANDIDATES).map { it.tx }.toList()

    /** Real money that left an account and is not already explained by something else. */
    private fun isPlainPayment(tx: Transaction, currency: String): Boolean =
        tx.direction == TransactionDirection.DEBIT && !tx.historyOnly && tx.linkedTransactionId == null &&
            tx.loanAccountId == null && tx.currencyCode.equals(currency, ignoreCase = true)

    private fun billEarlyDays(bill: Bill): Long {
        val period = bill.recurrence?.period ?: return BILL_EARLY_DAYS
        return minOf(BILL_EARLY_DAYS, (period.toTotalMonths() * 30 + period.days) / 2)
    }

    /** An early payment is looked for before today, a late one from before the day it was due. */
    private fun windowStart(due: Long, now: Long, earlyDays: Long): Long = minOf(due, now) - earlyDays * DAY_MILLIS

    private fun sameBiller(bill: Bill, tx: Transaction): Boolean =
        (bill.providerKey != null && bill.providerKey == BillDetector.providerKey(tx.merchant)) ||
            BillPayee.isPaidTo(bill, tx.merchant) || key(bill.name) == key(tx.merchant)

    private fun key(name: String?): String =
        name?.let { MerchantNormalizer.key(it).ifEmpty { it.trim().lowercase() } }.orEmpty()
}
