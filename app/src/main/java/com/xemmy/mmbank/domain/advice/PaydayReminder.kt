package com.xemmy.mmbank.domain.advice

import com.xemmy.mmbank.domain.account.CreditCardStatusCalculator
import com.xemmy.mmbank.domain.ledger.CaptureAlertGate
import com.xemmy.mmbank.domain.model.Transaction
import com.xemmy.mmbank.domain.model.TransactionDirection
import java.time.LocalDate
import java.time.temporal.ChronoUnit

/**
 * The opt-in "pay yourself first" reminder on payday (Money coach H5). Pure: the app
 * passes it the user's payday, the salary it last saw arrive and when it last reminded, and
 * posts once per pay cycle.
 */
object PaydayReminder {

    /** Still remind up to this many days after payday: the daily check may not run on the day itself. */
    const val LATE_DAYS = 3L

    /** At most one reminder per pay cycle, even when an early salary and the set payday are days apart. */
    const val MIN_GAP_DAYS = 20L

    /** A reminder to send: the payday it is for, and the amount to move to savings (null = no honest figure). */
    data class Due(val payday: LocalDate, val amount: Double?)

    /** Whether [tx], just captured, may be the salary: real money in, from a live message. */
    fun checks(tx: Transaction, nowMillis: Long, enabled: Boolean): Boolean =
        enabled && !tx.isDemo && tx.direction == TransactionDirection.CREDIT && CaptureAlertGate.isLiveAndFresh(tx, nowMillis)

    /**
     * The payday to remind about today, or null. A salary that landed in the last [LATE_DAYS] days
     * comes first, because that is the real payday, early or late. Otherwise the user's own payday
     * ([paydayOfMonth], clamped to short months) this month or at the end of last month.
     */
    fun due(today: LocalDate, paydayOfMonth: Int?, salaryLandedOn: LocalDate?, lastSentOn: LocalDate?): LocalDate? {
        if (lastSentOn != null && ChronoUnit.DAYS.between(lastSentOn, today) in 0 until MIN_GAP_DAYS) return null
        if (salaryLandedOn != null && recent(salaryLandedOn, today)) return salaryLandedOn
        val day = paydayOfMonth?.takeIf { it in 1..31 } ?: return null
        return CreditCardStatusCalculator.mostRecentDay(day, today).takeIf { recent(it, today) }
    }

    private fun recent(payday: LocalDate, today: LocalDate): Boolean =
        !payday.isAfter(today) && ChronoUnit.DAYS.between(payday, today) <= LATE_DAYS

    /**
     * What to move to savings. While the emergency fund is short, it is that card's monthly amount,
     * so the user's own target drives it. Otherwise it is 10% of a typical month's income, rounded
     * up to 50. Null while the data is not trustworthy, or when there is no income to size it from.
     */
    fun suggestedAmount(snapshot: AdviceSnapshot): Double? {
        if (snapshot.confidence.level == Confidence.LOW) return null
        val fund = AdviceRules.emergencyFund(snapshot)?.facts as? AdviceFacts.EmergencyFund
        fund?.perMonth?.takeIf { it > 0.0 }?.let { return it }
        val income = snapshot.baselines.medianIncome
        return if (income > 0.0) AdviceRules.ceilTo50(AdviceRules.SAVINGS_TARGET * income) else null
    }
}
