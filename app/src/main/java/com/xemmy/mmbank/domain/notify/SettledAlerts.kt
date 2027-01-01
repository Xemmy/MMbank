package com.xemmy.mmbank.domain.notify

import com.xemmy.mmbank.domain.advice.DataHealth
import com.xemmy.mmbank.domain.intelligence.UpcomingPayments
import com.xemmy.mmbank.domain.model.Transaction

/**
 * Which alerts on the phone have nothing left to say (0.201.0): the bill was paid, the payment got
 * its category in the app, the charge was deleted. "Rent due today" used to stay in the list for
 * days after the rent was paid. Pure and JVM-testable.
 */
object SettledAlerts {

    /** The kinds this can judge; the others (a budget passed, a big day, the digest) say what happened and stay. */
    val JUDGED: Set<AlertKind> = PaymentReminders.ALERT_KINDS + AlertKind.NEW_PAYMENT + AlertKind.UNUSUAL_CHARGE

    /**
     * @param showing the alerts in the phone's list now.
     * @param upcoming every real payment still to be made.
     * @param transactions every real row.
     */
    fun find(showing: Set<AlertTag>, upcoming: List<UpcomingPayments.Item>, transactions: List<Transaction>): List<AlertTag> {
        val due = upcoming.filter { PaymentReminders.stageOf(it) != null }.mapTo(mutableSetOf(), PaymentReminders::tagOf)
        val rows = transactions.associateBy { it.id }
        return showing.filter { tag ->
            when (tag.kind) {
                in PaymentReminders.ALERT_KINDS -> tag !in due
                // Filed, deleted, or found to be a transfer, which needs no category.
                AlertKind.NEW_PAYMENT -> rows[tag.about.toLongOrNull()].let { it?.categoryId != null || it == null || !DataHealth.needsReview(it) }
                AlertKind.UNUSUAL_CHARGE -> tag.about.toLongOrNull() !in rows
                else -> false
            }
        }
    }
}
