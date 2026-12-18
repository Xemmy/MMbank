package com.xemmy.mmbank.domain.advice

import com.xemmy.mmbank.domain.model.Bill
import com.xemmy.mmbank.domain.model.Subscription
import com.xemmy.mmbank.domain.model.Transaction
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId

/**
 * Closing a month (Money coach H4): review its rows, check the balances, confirm its bills and
 * subscriptions, read the report. Closed months are kept as "2026-11" strings in preferences, not
 * in backups (like the advice dismissals): closing is a habit on this phone, not data.
 */
object MonthlyClose {

    /** The coach suggests closing last month from the 1st to this day of the month. */
    const val REMIND_UNTIL_DAY = 10

    enum class StepKind { REVIEW, RECONCILE, RECURRING, REPORT }

    /** [count] is what is left to do (rows, accounts, bills and subscriptions); 0 for the report. */
    data class Step(val kind: StepKind, val done: Boolean, val count: Int, val action: AdviceAction)

    data class Inputs(
        /** The month's rows still to review ([DataHealth.needsReview]). */
        val toReview: Int,
        /** Active accounts with an open integrity issue. */
        val accountsToCheck: Int,
        /** The month's bills not marked paid. */
        val billsOpen: Int,
        /** Subscriptions expected in the month with no charge seen. */
        val subscriptionsOpen: Int,
        /** The report was opened from the checklist this visit. */
        val reportSeen: Boolean,
    )

    fun key(month: YearMonth): String = month.toString()

    fun steps(i: Inputs): List<Step> = listOf(
        Step(StepKind.REVIEW, i.toReview == 0, i.toReview, AdviceAction.REVIEW_TRANSACTIONS),
        Step(StepKind.RECONCILE, i.accountsToCheck == 0, i.accountsToCheck, AdviceAction.INTEGRITY),
        Step(
            StepKind.RECURRING,
            i.billsOpen + i.subscriptionsOpen == 0,
            i.billsOpen + i.subscriptionsOpen,
            if (i.billsOpen > 0 || i.subscriptionsOpen == 0) AdviceAction.BILLS else AdviceAction.SUBSCRIPTIONS,
        ),
        Step(StepKind.REPORT, i.reportSeen, 0, AdviceAction.MONTHLY_REPORT),
    )

    fun canClose(steps: List<Step>): Boolean = steps.all { it.done }

    /** Last month, unless it is already closed. */
    fun monthToClose(today: LocalDate, closed: Set<String>): YearMonth? =
        YearMonth.from(today).minusMonths(1).takeIf { key(it) !in closed }

    /** The month the coach's "Close November" card is for: early in the month, when last month had activity. */
    fun reminderMonth(today: LocalDate, closed: Set<String>, hadActivity: (YearMonth) -> Boolean): YearMonth? {
        if (today.dayOfMonth > REMIND_UNTIL_DAY) return null
        return monthToClose(today, closed)?.takeIf(hadActivity)
    }

    private fun YearMonth.startMillis(zone: ZoneId): Long = atDay(1).atStartOfDay(zone).toInstant().toEpochMilli()

    private fun YearMonth.endMillis(zone: ZoneId): Long = plusMonths(1).startMillis(zone)

    fun inMonth(millis: Long, month: YearMonth, zone: ZoneId): Boolean =
        YearMonth.from(Instant.ofEpochMilli(millis).atZone(zone)) == month

    fun toReview(transactions: List<Transaction>, month: YearMonth, zone: ZoneId): Int =
        transactions.count { !it.isDemo && inMonth(it.timestampMillis, month, zone) && DataHealth.needsReview(it) }

    /**
     * A bill still due on or before the month's end that was not paid during the month. Paying a bill
     * moves its due date on, so a paid one no longer counts.
     */
    fun billsOpen(bills: List<Bill>, month: YearMonth, zone: ZoneId): Int = bills.count { bill ->
        val paidInMonth = bill.lastPaidMillis?.let { inMonth(it, month, zone) } == true
        bill.nextDueDateMillis < month.endMillis(zone) && !paidInMonth
    }

    /**
     * An active subscription that should have charged by the month's end but was last seen before the
     * month started: it may have stopped, or its charge was missed. Dismissing it or matching the
     * charge clears it.
     */
    fun subscriptionsOpen(subscriptions: List<Subscription>, month: YearMonth, zone: ZoneId): Int =
        subscriptions.count { s ->
            !s.dismissed &&
                s.nextDueDateMillis < month.endMillis(zone) &&
                s.lastSeenMillis < month.startMillis(zone)
        }
}
