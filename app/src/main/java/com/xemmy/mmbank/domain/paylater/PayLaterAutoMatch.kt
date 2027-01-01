package com.xemmy.mmbank.domain.paylater

import com.xemmy.mmbank.domain.model.PayLaterInstallment
import com.xemmy.mmbank.domain.model.PayLaterPlan
import com.xemmy.mmbank.domain.model.Transaction
import com.xemmy.mmbank.domain.model.TransactionDirection
import com.xemmy.mmbank.domain.model.TransactionKind
import com.xemmy.mmbank.domain.model.TransactionSource
import com.xemmy.mmbank.domain.parser.MerchantNormalizer
import kotlin.math.abs

/**
 * When every Tabby installment arrives as its own SMS, a new debit that fits the next unpaid
 * installment of an open plan *is* that payment: mark it paid instead of recording another one,
 * so the money is not counted twice. Pure.
 *
 * A payment whose SMS never arrived does not stop the plan: the installment paid is the earliest
 * unpaid one that is due around the charge, not simply the first unpaid one ([match]). A payment
 * the user already recorded with "Pay" is the same payment when its SMS turns up ([matchRecorded]).
 */
object PayLaterAutoMatch {

    data class Match(val plan: PayLaterPlan, val installment: PayLaterInstallment)

    private const val WINDOW_MILLIS = 7L * 24 * 60 * 60 * 1000

    /** How far the bank's message may be from the day the user said they paid. */
    private const val RECORDED_WINDOW_MILLIS = 3L * 24 * 60 * 60 * 1000

    private fun key(name: String?): String =
        name?.let { MerchantNormalizer.key(it).ifEmpty { it.trim().lowercase() } }.orEmpty()

    fun match(plans: List<PayLaterPlan>, installments: List<PayLaterInstallment>, tx: Transaction): Match? =
        plansPaidBy(plans, installments, tx).mapNotNull { plan ->
            installments
                .filter { it.planId == plan.id && !it.isPaid && fits(it, tx, plan) }
                .filter { abs(tx.timestampMillis - it.dueDateMillis) <= WINDOW_MILLIS }
                .minByOrNull { it.number }
                ?.let { Match(plan, it) }
        }.minWithOrNull(
            compareBy<Match> { PayLaterAmounts.rank(tx.amount, it.installment.amount) }
                .thenBy { abs(tx.timestampMillis - it.installment.dueDateMillis) },
        )

    /**
     * The installment the user already marked paid with "Pay", when [tx] is the bank's message for that
     * same payment: the row "Pay" recorded is then replaced by the real one. [recorded] is each payment
     * row by id; only rows "Pay" itself wrote count, never a captured or already matched one.
     *
     * An installment the user only marked paid has no row at all; the message is that payment when it
     * names the provider ("Tabby"). A purchase at the same shop for the same money is not enough.
     */
    fun matchRecorded(
        plans: List<PayLaterPlan>,
        installments: List<PayLaterInstallment>,
        recorded: Map<Long, Transaction>,
        tx: Transaction,
    ): Match? =
        plansPaidBy(plans, installments, tx).flatMap { plan ->
            installments.filter { it.planId == plan.id && fits(it, tx, plan) && paidAround(it, tx) }
                .filter { installment ->
                    val rowId = installment.paymentTransactionId ?: return@filter namesProvider(plan, tx)
                    val row = recorded[rowId]
                    row != null && row.id != tx.id && row.source == TransactionSource.MANUAL &&
                        row.matchedRuleName == PayLaterPayment.LABEL
                }
                .map { Match(plan, it) }
        }.minByOrNull { abs(tx.timestampMillis - (it.installment.paidAtMillis ?: 0L)) }

    /** Whether [installment] was marked paid within a few days of [tx], so its payment row is worth reading. */
    fun paidAround(installment: PayLaterInstallment, tx: Transaction): Boolean =
        installment.paidAtMillis?.let { abs(tx.timestampMillis - it) <= RECORDED_WINDOW_MILLIS } == true

    private fun namesProvider(plan: PayLaterPlan, tx: Transaction): Boolean {
        val provider = key(plan.provider)
        return provider.isNotEmpty() &&
            (key(tx.merchant) == provider || PayLaterProviders.providerOf(tx.merchant, tx.rawMessage, tx.sender)?.let(::key) == provider)
    }

    /** A message from the plan's provider, or a charge that names it, may carry the provider's fee. */
    private fun fits(installment: PayLaterInstallment, tx: Transaction, plan: PayLaterPlan): Boolean {
        val paid = PayLaterProviders.providerOf(tx.merchant, tx.rawMessage, tx.sender)
        return PayLaterAmounts.fits(tx.amount, installment.amount, fromProvider = paid != null && key(paid) == key(plan.provider))
    }

    /** The plans [tx] could be a payment of, judged by what kind of row it is, its currency and who it names. */
    private fun plansPaidBy(plans: List<PayLaterPlan>, installments: List<PayLaterInstallment>, tx: Transaction): List<PayLaterPlan> {
        if (tx.direction != TransactionDirection.DEBIT || tx.kind != TransactionKind.SPEND || tx.excludeFromStats) return emptyList()
        if (tx.id != 0L && installments.any { it.paymentTransactionId == tx.id }) return emptyList()
        val txKey = key(tx.merchant)
        // The card's charge names Tabby however its bank words it ("at Tabby", "TABBY FZ LLC"),
        // even when the parser found no merchant -- the paying card can be any bank's.
        val paidProvider = PayLaterProviders.providerOf(tx.merchant, tx.rawMessage, tx.sender)?.let(::key)
        if (txKey.isEmpty() && paidProvider == null) return emptyList()
        return plans.filter { plan ->
            val isItsOwnPurchase = plan.sourceTransactionId == tx.id && tx.id != 0L
            val sameName = txKey.isNotEmpty() && (txKey == key(plan.merchant) || txKey == key(plan.provider))
            !isItsOwnPurchase && plan.currencyCode.equals(tx.currencyCode, ignoreCase = true) &&
                (sameName || paidProvider == key(plan.provider))
        }
    }
}
