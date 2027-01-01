package com.xemmy.mmbank.domain.intelligence

import com.xemmy.mmbank.domain.model.SavingsGoal
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.Instant
import java.time.YearMonth
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import kotlin.math.ceil

/**
 * Projects when a [SavingsGoal] will be reached from its current progress and
 * the ledger's recent average monthly net savings (see [DashboardStats.avgMonthlyNet]
 * / [com.xemmy.mmbank.ui.screens.dashboard.computeDashboardStats] -- the same
 * figure the Dashboard already computes, reused here rather than duplicated).
 *
 * Pure and top-level so it's JVM-testable; the caller supplies the average and
 * the current time.
 */
object GoalForecaster {

    /** Null fields mean "can't project" -- no positive average savings to pace against. */
    data class Forecast(
        val monthsToTarget: Int?,
        val projectedCompletionMillis: Long?,
    )

    /**
     * Rounds the remaining amount up to whole months at [averageMonthlyNetSavings]
     * per month. Already-reached goals report zero months, due now. A
     * non-positive average (spending more than earning, on average) can never
     * close a positive gap, so it reports an unknown projection rather than an
     * infinite or negative one.
     */
    fun forecast(
        goal: SavingsGoal,
        averageMonthlyNetSavings: BigDecimal,
        nowMillis: Long,
        zone: ZoneId = ZoneId.systemDefault(),
    ): Forecast {
        val remaining = goal.targetAmount - goal.currentAmount
        if (remaining.signum() <= 0) return Forecast(monthsToTarget = 0, projectedCompletionMillis = nowMillis)
        if (averageMonthlyNetSavings.signum() <= 0) return Forecast(null, null)

        val months = ceil(remaining.toDouble() / averageMonthlyNetSavings.toDouble()).toInt().coerceAtLeast(1)
        val projected = Instant.ofEpochMilli(nowMillis)
            .atZone(zone)
            .toLocalDate()
            .plusMonths(months.toLong())
            .atStartOfDay(zone)
            .toInstant()
            .toEpochMilli()
        return Forecast(monthsToTarget = months, projectedCompletionMillis = projected)
    }

    /** What has to go in each month to be ready by the goal's own date. */
    data class Needed(val perMonth: BigDecimal, val months: Int)

    /**
     * The monthly amount that gets [goal] there by its target date, one payment a month from now on
     * (at least one), rounded up to a whole unit. Null without a date, when the goal is already reached, or once the date has passed
     * ([isLate] says so instead).
     */
    fun neededPerMonth(goal: SavingsGoal, nowMillis: Long, zone: ZoneId = ZoneId.systemDefault()): Needed? {
        val target = goal.targetDateMillis ?: return null
        val remaining = goal.targetAmount - goal.currentAmount
        if (remaining.signum() <= 0 || isLate(goal, nowMillis, zone)) return null
        val months = ChronoUnit.MONTHS.between(monthOf(nowMillis, zone), monthOf(target, zone)).toInt().coerceAtLeast(1)
        return Needed(remaining.divide(BigDecimal(months), 0, RoundingMode.CEILING), months)
    }

    /** True when [goal]'s own date has passed and it is still short. */
    fun isLate(goal: SavingsGoal, nowMillis: Long, zone: ZoneId = ZoneId.systemDefault()): Boolean {
        val target = goal.targetDateMillis ?: return false
        if (goal.currentAmount >= goal.targetAmount) return false
        return dayOf(target, zone).isBefore(dayOf(nowMillis, zone))
    }

    private fun dayOf(millis: Long, zone: ZoneId) = Instant.ofEpochMilli(millis).atZone(zone).toLocalDate()

    private fun monthOf(millis: Long, zone: ZoneId) = YearMonth.from(dayOf(millis, zone))
}
