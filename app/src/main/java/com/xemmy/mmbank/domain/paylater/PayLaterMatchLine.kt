package com.xemmy.mmbank.domain.paylater

import com.xemmy.mmbank.domain.model.PayLaterInstallment
import com.xemmy.mmbank.domain.model.PayLaterPlan
import com.xemmy.mmbank.ui.util.Say

/**
 * The detail sheet's "Matched to …" line: which Pay Later payment a transaction settled, or which
 * purchase it is the source of. Pure.
 */
object PayLaterMatchLine {

    /**
     * "Matched to Tabby payment 2 of 4 for Noon", or "Split into 4 payments with Tabby" when
     * [transactionId] is the purchase a plan splits; null when it is neither.
     */
    fun forTransaction(
        transactionId: Long,
        plans: List<PayLaterPlan>,
        installments: List<PayLaterInstallment>,
        say: Say = Say.English,
    ): String? {
        if (transactionId == 0L) return null
        val paid = installments.firstOrNull { it.paymentTransactionId == transactionId }
        if (paid != null) {
            val plan = plans.firstOrNull { it.id == paid.planId } ?: return null
            return say("paylater_line_matched", "Matched to %1\$s payment %2\$s of %3\$s for %4\$s", plan.provider, paid.number.toString(), plan.installmentCount.toString(), plan.merchant)
        }
        val source = plans.firstOrNull { it.sourceTransactionId == transactionId } ?: return null
        return say("paylater_line_split", "Split into %1\$s payments with %2\$s", source.installmentCount.toString(), source.provider)
    }
}
