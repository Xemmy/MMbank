package com.xemmy.mmbank.domain.paylater

import com.xemmy.mmbank.domain.model.PayLaterInstallment
import com.xemmy.mmbank.domain.model.PayLaterPlan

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
    ): String? {
        if (transactionId == 0L) return null
        val paid = installments.firstOrNull { it.paymentTransactionId == transactionId }
        if (paid != null) {
            val plan = plans.firstOrNull { it.id == paid.planId } ?: return null
            return "Matched to ${plan.provider} payment ${paid.number} of ${plan.installmentCount} for ${plan.merchant}"
        }
        val source = plans.firstOrNull { it.sourceTransactionId == transactionId } ?: return null
        return "Split into ${source.installmentCount} payments with ${source.provider}"
    }
}
