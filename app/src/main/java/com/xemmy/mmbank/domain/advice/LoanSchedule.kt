package com.xemmy.mmbank.domain.advice

import com.xemmy.mmbank.domain.account.CreditCardStatusCalculator
import com.xemmy.mmbank.domain.intelligence.UpcomingPayments
import com.xemmy.mmbank.domain.model.Account
import com.xemmy.mmbank.domain.model.AccountType
import com.xemmy.mmbank.domain.model.Transaction
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId

/**
 * When each loan's next instalment falls, from the loan account's instalment amount and due day.
 *
 * A bank deduction is not always captured, so a missed payment must not read as overdue forever:
 * - the due date is this month's due day;
 * - once it is more than [OVERDUE_GRACE_DAYS] days past it counts as paid (captured or not) and the
 *   next one is next month's;
 * - a payment linked to the loan in the [PAID_LOOKBACK_DAYS] days before the due date also moves it on,
 *   but never one from before the midpoint since the previous due date (a late previous instalment).
 *
 * Pure and JVM-testable.
 */
object LoanSchedule {

    const val OVERDUE_GRACE_DAYS = 5L
    const val PAID_LOOKBACK_DAYS = 25L

    fun due(
        accounts: List<Account>,
        transactions: List<Transaction>,
        today: LocalDate,
        zone: ZoneId = ZoneId.systemDefault(),
    ): List<UpcomingPayments.LoanDue> = accounts
        .filter { it.type == AccountType.LOAN && !it.archived && !it.isDemo }
        .mapNotNull { loan ->
            val amount = loan.nextInstallmentAmount?.takeIf { it.signum() > 0 } ?: return@mapNotNull null
            if ((loan.outstandingBalance?.signum() ?: 1) <= 0) return@mapNotNull null
            val day = loan.dueDayOfMonth?.takeIf { it in 1..31 } ?: return@mapNotNull null
            val payments = transactions.filter { it.loanAccountId == loan.id }

            fun dayOf(month: YearMonth) = CreditCardStatusCalculator.clampedDay(month, day)
            fun paidSince(date: LocalDate): Boolean {
                // A late payment of the previous instalment must not count for this one: the lookback
                // never reaches back past the midpoint between the previous due date and this one.
                val prevDue = dayOf(YearMonth.from(date).minusMonths(1))
                val midpoint = prevDue.plusDays(java.time.temporal.ChronoUnit.DAYS.between(prevDue, date) / 2)
                val start = maxOf(date.minusDays(PAID_LOOKBACK_DAYS), midpoint)
                val from = start.atStartOfDay(zone).toInstant().toEpochMilli()
                return payments.any { it.timestampMillis >= from }
            }

            var month = YearMonth.from(today)
            var date = dayOf(month)
            if (date.isBefore(today.minusDays(OVERDUE_GRACE_DAYS))) {
                month = month.plusMonths(1)
                date = dayOf(month)
            }
            if (paidSince(date)) {
                month = month.plusMonths(1)
                date = dayOf(month)
            }
            UpcomingPayments.LoanDue(loan.name, amount, loan.currencyCode, date)
        }
        .sortedBy { it.dueDate }
}
