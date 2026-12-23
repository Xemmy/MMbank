package com.xemmy.mmbank.ui.screens.plan

import com.xemmy.mmbank.domain.budget.CategoryBudgetCalculator
import com.xemmy.mmbank.domain.intelligence.BillReminders
import com.xemmy.mmbank.domain.intelligence.UpcomingPayments
import com.xemmy.mmbank.domain.model.Bill
import com.xemmy.mmbank.domain.model.SavingsGoal
import com.xemmy.mmbank.domain.paylater.PayLaterSummary
import com.xemmy.mmbank.domain.model.Subscription
import java.math.BigDecimal
import java.math.RoundingMode

/** Builds one sentence: a resource key (`plan_status_<key>`), the English template, its arguments. */
typealias PlanSay = (key: String, english: String, args: Array<out Any>) -> String

/**
 * The one-line live status under each Plan card ("2 near their cap", "1 due
 * this week") so the tab says what needs attention without opening every tool
 * (Phase 3). Pure: each function returns null when there is nothing to say,
 * and the screen simply shows no line. Money formatting is passed in, so this
 * stays free of the UI layer's formatters.
 */
object PlanStatus {

    /** English reference wording; the app passes a resource-backed [Say] instead. */
    val English: PlanSay = { _, english, args -> String.format(java.util.Locale.US, english, *args) }

    private const val DUE_SOON_DAYS = 7L

    fun budgets(statuses: List<CategoryBudgetCalculator.CategoryBudgetStatus>, say: PlanSay = English): String? {
        if (statuses.isEmpty()) return null
        val over = statuses.count { it.state == CategoryBudgetCalculator.BudgetState.OVER }
        val near = statuses.count { it.state == CategoryBudgetCalculator.BudgetState.NEAR }
        return when {
            over > 0 && near > 0 -> say("budgets_over_near", "%1\$d over budget · %2\$d near their cap", arrayOf(over, near))
            over > 0 -> say("budgets_over", "%1\$d over budget", arrayOf(over))
            near > 0 -> say("budgets_near", "%1\$d near their cap", arrayOf(near))
            else -> say("budgets_on_track", "All %1\$d on track", arrayOf(statuses.size))
        }
    }

    fun bills(bills: List<Bill>, nowMillis: Long, say: PlanSay = English): String? {
        if (bills.isEmpty()) return null
        val days = bills.map { it to BillReminders.daysUntil(it, nowMillis) }
        val overdue = days.count { it.second < 0 }
        val soon = days.count { it.second in 0..DUE_SOON_DAYS }
        return when {
            overdue > 0 && soon > 0 -> say("bills_overdue_soon", "%1\$d overdue · %2\$d due this week", arrayOf(overdue, soon))
            overdue > 0 -> say("bills_overdue", "%1\$d overdue", arrayOf(overdue))
            soon > 0 -> say("bills_soon", "%1\$d due this week", arrayOf(soon))
            else -> {
                // Nothing is overdue or within a week, so the soonest one is at least 8 days away.
                val (next, d) = days.minBy { it.second }
                say("bills_next", "Next: %1\$s in %2\$d days", arrayOf(next.name, d))
            }
        }
    }

    /**
     * "1 overdue · AED 1,240.00 due in the next 7 days" (the amount includes what is overdue), or the next
     * payment when the week is clear. Currencies are listed side by side, never added up.
     */
    fun upcoming(items: List<UpcomingPayments.Item>, money: (BigDecimal, String) -> String, say: PlanSay = English): String? {
        if (items.isEmpty()) return null
        val week = items.filter { it.daysUntil <= UpcomingPayments.WEEK_DAYS }
        if (week.isEmpty()) {
            val next = items.minBy { it.daysUntil }
            return say("bills_next", "Next: %1\$s in %2\$d days", arrayOf(next.name, next.daysUntil))
        }
        val totals = UpcomingPayments.dueWithin(items, UpcomingPayments.WEEK_DAYS)
        val due = if (totals.isEmpty()) week.size.toString() else totals.entries.joinToString(" + ") { (currency, sum) -> money(sum, currency) }
        val overdue = week.count { it.daysUntil < 0 }
        return if (overdue > 0) {
            say("upcoming_overdue_week", "%1\$d overdue · %2\$s due in the next 7 days", arrayOf(overdue, due))
        } else {
            say("upcoming_week", "%1\$s due in the next 7 days", arrayOf(due))
        }
    }

    /** "5 active · AED 140.00/month" when they share one currency, else just the count. */
    fun subscriptions(subscriptions: List<Subscription>, money: (BigDecimal, String) -> String, say: PlanSay = English): String? {
        val active = subscriptions.filter { !it.dismissed && it.endedAtMillis == null }
        if (active.isEmpty()) return null
        val perMonth = com.xemmy.mmbank.domain.intelligence.SubscriptionTotals.byCurrency(active)
            .associate { it.currency to it.perMonth }
        val count = say("subs_active", "%1\$d active", arrayOf(active.size))
        return perMonth.entries.singleOrNull()?.let { (currency, total) -> say("subs_active_month", "%1\$s · %2\$s/month", arrayOf(count, money(total, currency))) } ?: count
    }

    /** "AED 81.83 due in 9 days" / "2 overdue" / "AED 81.83 due today"; null with nothing owed. */
    fun payLater(unpaid: List<PayLaterSummary.Row>, money: (BigDecimal, String) -> String, say: PlanSay = English): String? {
        val overdue = PayLaterSummary.overdue(unpaid).size
        val next = PayLaterSummary.nextDue(unpaid) ?: return null
        if (overdue > 0) return say("paylater_overdue", "%1\$d overdue", arrayOf(overdue))
        val whenText = when (next.daysUntil) {
            0L -> say("paylater_today", "today", emptyArray())
            1L -> say("paylater_tomorrow", "tomorrow", emptyArray())
            else -> say("paylater_in_days", "in %1\$d days", arrayOf(next.daysUntil))
        }
        return say("paylater_due", "%1\$s due %2\$s", arrayOf(money(next.amount, next.currencyCode), whenText))
    }

    fun goals(goals: List<SavingsGoal>, say: PlanSay = English): String? {
        val active = goals.filter { !it.archived }
        if (active.isEmpty()) return null
        val unfinished = active.filter { it.progressFraction < 1.0 }
        if (unfinished.isEmpty()) return say("goals_all_reached", "All %1\$d reached", arrayOf(active.size))
        val closest = unfinished.maxBy { it.progressFraction }
        // Exact and rounded down: 99.6% must not read as a finished 100%.
        val pct = closest.currentAmount.multiply(BigDecimal(100)).divide(closest.targetAmount, 0, RoundingMode.DOWN).toInt()
        return if (active.size == 1) {
            say("goals_one", "1 goal · closest: %1\$s %2\$d%%", arrayOf(closest.title, pct))
        } else {
            say("goals_many", "%1\$d goals · closest: %2\$s %3\$d%%", arrayOf(active.size, closest.title, pct))
        }
    }

    fun forEntries(
        budgets: List<CategoryBudgetCalculator.CategoryBudgetStatus>,
        bills: List<Bill>,
        subscriptions: List<Subscription>,
        goals: List<SavingsGoal>,
        nowMillis: Long,
        money: (BigDecimal, String) -> String,
        payLater: List<PayLaterSummary.Row> = emptyList(),
        say: PlanSay = English,
        upcoming: List<UpcomingPayments.Item> = emptyList(),
    ): Map<PlanEntry, String> = buildMap {
        upcoming(upcoming, money, say)?.let { put(PlanEntry.UPCOMING, it) }
        budgets(budgets, say)?.let { put(PlanEntry.BUDGETS, it) }
        bills(bills, nowMillis, say)?.let { put(PlanEntry.BILLS, it) }
        val running = com.xemmy.mmbank.domain.intelligence.SubscriptionTotals.running(subscriptions, nowMillis)
        subscriptions(running, money, say)?.let { put(PlanEntry.SUBSCRIPTIONS, it) }
        payLater(payLater, money, say)?.let { put(PlanEntry.PAY_LATER, it) }
        goals(goals, say)?.let { put(PlanEntry.GOALS, it) }
    }
}
