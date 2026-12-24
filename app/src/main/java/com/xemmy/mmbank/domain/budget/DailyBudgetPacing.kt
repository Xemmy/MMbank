package com.xemmy.mmbank.domain.budget

import com.xemmy.mmbank.domain.ledger.LedgerMath
import com.xemmy.mmbank.domain.model.Transaction
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/**
 * How today stands against the monthly budget: the one figure behind the Daily budget widget,
 * Insights' "Today's pace" and the overspend alert, so all three always agree.
 */
data class DailyBudget(
    val monthlyBudget: BigDecimal,
    /** Net spending of the month so far, today included, in the main currency. Never negative. */
    val spentThisMonth: BigDecimal,
    /** Net spending of today. Never negative: a refund on an older purchase loosens the days left instead. */
    val spentToday: BigDecimal,
    /** What today's share of the budget was when the day began. Never negative. */
    val allowance: BigDecimal,
) {
    /** How far the month is past its budget; zero while it is not. */
    val monthOver: BigDecimal get() = (spentThisMonth - monthlyBudget).max(BigDecimal.ZERO)

    val standing: Standing
        get() = when {
            monthOver.signum() > 0 -> Standing.MONTH_OVER
            spentToday > allowance -> Standing.TODAY_OVER
            else -> Standing.LEFT
        }

    /** The amount [standing] is about: left to spend today, over today's share, or over the month's budget. */
    val amount: BigDecimal
        get() = when (standing) {
            Standing.MONTH_OVER -> monthOver
            Standing.TODAY_OVER -> spentToday - allowance
            Standing.LEFT -> allowance - spentToday
        }

    enum class Standing { LEFT, TODAY_OVER, MONTH_OVER }
}

/** What the overspend alert says about one payment; see [DailyBudgetPacing.alertFor]. */
sealed interface DailyBudgetAlert {
    /** The payment took today past its share. */
    data class TodayOver(val spentToday: BigDecimal, val over: BigDecimal, val allowance: BigDecimal) : DailyBudgetAlert

    /** The payment took the month past its budget. */
    data class MonthOver(val spentThisMonth: BigDecimal, val over: BigDecimal, val monthlyBudget: BigDecimal) : DailyBudgetAlert
}

/**
 * Real-time daily-spend pacing: how much is left to spend today, and whether
 * a just-recorded debit blew past it.
 *
 * Deliberately named apart from [com.xemmy.mmbank.domain.ai.AiDailyBudget] --
 * that object caps automatic Gate-2 AI *requests* per day and is unrelated to
 * money. This one paces the user's own *spending* against their monthly
 * budget, so the two can't be confused despite the similar-sounding name.
 *
 * Pure state-in/state-out logic, decoupled from persistence (AppPreferences)
 * and from the wall clock (the caller supplies the day), so it's JVM-testable
 * without Robolectric.
 */
object DailyBudgetPacing {

    /**
     * [today] against [monthlyBudget], or null while no budget is set. Payments in another currency
     * count at [convert]'s rate ([CategoryBudgetCalculator.converter]), like on the Budgets page;
     * one without a rate can't be counted.
     */
    fun measure(
        transactions: List<Transaction>,
        monthlyBudget: BigDecimal,
        fixedExpenses: BigDecimal,
        convert: (String, BigDecimal) -> BigDecimal?,
        today: LocalDate,
        zone: ZoneId,
    ): DailyBudget? {
        if (monthlyBudget.signum() <= 0) return null
        val monthStart = today.withDayOfMonth(1).atStartOfDay(zone).toInstant().toEpochMilli()
        val dayStart = today.atStartOfDay(zone).toInstant().toEpochMilli()
        val dayEnd = today.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
        var before = BigDecimal.ZERO
        var onDay = BigDecimal.ZERO
        for (tx in transactions) {
            if (tx.timestampMillis < monthStart || tx.timestampMillis >= dayEnd || !LedgerMath.affectsSpend(tx)) continue
            val amount = convert(tx.currencyCode, LedgerMath.spendDelta(tx)) ?: continue
            if (tx.timestampMillis >= dayStart) onDay += amount else before += amount
        }
        val spentThisMonth = (before + onDay).max(BigDecimal.ZERO)
        val spentToday = onDay.max(BigDecimal.ZERO)
        val allowance = dailyAllowance(
            monthlyBudget = monthlyBudget,
            fixedExpenses = fixedExpenses,
            spentSoFar = (before + onDay - spentToday).max(BigDecimal.ZERO),
            remainingDaysInMonth = remainingDaysInMonth(today),
        ).max(BigDecimal.ZERO)
        return DailyBudget(monthlyBudget, spentThisMonth, spentToday, allowance)
    }

    /**
     * What to say about [recorded], a payment just captured, or null when it changes nothing worth
     * saying. The whole day counts, not only this payment, so many small ones are noticed too, and
     * each limit is announced when it is crossed, not again for every payment after it.
     *
     * Rows stored after [recorded] are left out: each of them is judged on its own turn.
     */
    fun alertFor(
        recorded: Transaction,
        transactions: List<Transaction>,
        monthlyBudget: BigDecimal,
        fixedExpenses: BigDecimal,
        convert: (String, BigDecimal) -> BigDecimal?,
        today: LocalDate,
        zone: ZoneId,
    ): DailyBudgetAlert? {
        val earlier = transactions.filter { it.id < recorded.id }
        val before = measure(earlier, monthlyBudget, fixedExpenses, convert, today, zone) ?: return null
        val after = measure(earlier + recorded, monthlyBudget, fixedExpenses, convert, today, zone) ?: return null
        if (before.standing == DailyBudget.Standing.MONTH_OVER) return null
        if (after.standing == DailyBudget.Standing.MONTH_OVER) {
            return DailyBudgetAlert.MonthOver(after.spentThisMonth, after.monthOver, monthlyBudget)
        }
        // A purchase of yesterday that arrives late lowers today's share, but it is not today's spending.
        val isOfToday = Instant.ofEpochMilli(recorded.timestampMillis).atZone(zone).toLocalDate() == today
        val crossed = before.standing == DailyBudget.Standing.LEFT && after.standing == DailyBudget.Standing.TODAY_OVER
        // With nothing to spend per day (fixed expenses take it all) every day would raise an alert.
        if (!isOfToday || !crossed || after.allowance.signum() == 0) return null
        return DailyBudgetAlert.TodayOver(after.spentToday, after.amount, after.allowance)
    }

    /**
     * `(monthlyBudget - max(fixedExpenses, spentSoFar)) / remainingDaysInMonth`,
     * rounded to 2 decimal places. A month with no remaining days left (the
     * caller rolled past it without re-deriving [remainingDaysInMonth]) yields
     * zero rather than dividing by zero.
     */
    fun dailyAllowance(
        monthlyBudget: BigDecimal,
        fixedExpenses: BigDecimal,
        spentSoFar: BigDecimal,
        remainingDaysInMonth: Int,
    ): BigDecimal {
        if (remainingDaysInMonth <= 0) return BigDecimal.ZERO
        // Fixed expenses are money already committed; once paid they are part of
        // spentSoFar, so subtracting both counted them twice. Commit whichever is
        // larger: the unpaid fixed total, or what has actually gone out.
        val committed = fixedExpenses.max(spentSoFar)
        val remaining = monthlyBudget - committed
        return remaining.divide(BigDecimal(remainingDaysInMonth), 2, RoundingMode.HALF_UP)
    }

    /** Days left in [today]'s month, counting [today] itself -- used to derive [remainingDaysInMonth]. */
    fun remainingDaysInMonth(today: LocalDate): Int = today.lengthOfMonth() - today.dayOfMonth + 1
}
