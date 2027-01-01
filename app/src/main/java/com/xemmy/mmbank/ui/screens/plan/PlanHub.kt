package com.xemmy.mmbank.ui.screens.plan

import com.xemmy.mmbank.R
import com.xemmy.mmbank.ui.navigation.Routes

/**
 * The Plan hub's sections, in screen order (0.183.0). [OVERVIEW] is the summary at the top and has
 * no heading; the others are headed on screen (`PlanScreen`'s `headingRes`).
 */
enum class PlanGroup { OVERVIEW, GOING_OUT, SAVING }

/**
 * One tool on the Plan hub. [route] is the NavHost destination it opens. The entries are listed in
 * screen order, each group's tools together (`PlanHubTest.groupsAreContiguous`). [title] and
 * [subtitle] are the English wording the app-wide search looks through; the screen shows [titleRes]
 * and [subtitleRes], which say the same (`PlanHubTest.screenTextMatchesTheSearchedText`).
 */
enum class PlanEntry(val route: String, val title: String, val subtitle: String, val group: PlanGroup) {
    UPCOMING(Routes.UPCOMING, "Upcoming payments", "Everything about to be paid, in one list", PlanGroup.OVERVIEW),
    BUDGETS(Routes.BUDGETS, "Budgets", "Set a monthly limit per category and see how much is used", PlanGroup.GOING_OUT),
    BILLS(Routes.BILLS, "Bills", "Recurring bills and what's due soon", PlanGroup.GOING_OUT),
    SUBSCRIPTIONS(Routes.SUBSCRIPTIONS, "Subscriptions", "What renews every month or year, and what it costs", PlanGroup.GOING_OUT),
    PAY_LATER(Routes.PAY_LATER, "Pay Later", "Tabby and other split purchases, and what's due next", PlanGroup.GOING_OUT),
    DEBT(Routes.DEBT_PLANNER, "Debt payoff", "Plan the fastest or cheapest way out", PlanGroup.GOING_OUT),
    GOALS(Routes.GOALS, "Goals", "Savings targets and progress", PlanGroup.SAVING),
    SPLITS(Routes.SPLITS, "Splits", "Shared expenses and who owes whom", PlanGroup.SAVING),
    REWARDS(Routes.CASHBACK, "Rewards", "Which card to use, and the cashback it earns", PlanGroup.SAVING),
    ;

    companion object {
        /** The hub's sections in screen order, each with its tools; empty groups are left out. */
        fun grouped(): List<Pair<PlanGroup, List<PlanEntry>>> =
            PlanGroup.entries.map { group -> group to PlanEntry.entries.filter { it.group == group } }
                .filter { it.second.isNotEmpty() }
    }
}

internal fun PlanEntry.titleRes(): Int = when (this) {
    PlanEntry.UPCOMING -> R.string.plan_entry_upcoming
    PlanEntry.BUDGETS -> R.string.plan_entry_budgets
    PlanEntry.BILLS -> R.string.plan_entry_bills
    PlanEntry.SUBSCRIPTIONS -> R.string.plan_entry_subscriptions
    PlanEntry.PAY_LATER -> R.string.plan_entry_pay_later
    PlanEntry.DEBT -> R.string.plan_entry_debt
    PlanEntry.GOALS -> R.string.plan_entry_goals
    PlanEntry.SPLITS -> R.string.plan_entry_splits
    PlanEntry.REWARDS -> R.string.plan_entry_rewards
}

internal fun PlanEntry.subtitleRes(): Int = when (this) {
    PlanEntry.UPCOMING -> R.string.plan_entry_upcoming_about
    PlanEntry.BUDGETS -> R.string.plan_entry_budgets_about
    PlanEntry.BILLS -> R.string.plan_entry_bills_about
    PlanEntry.SUBSCRIPTIONS -> R.string.plan_entry_subscriptions_about
    PlanEntry.PAY_LATER -> R.string.plan_entry_pay_later_about
    PlanEntry.DEBT -> R.string.plan_entry_debt_about
    PlanEntry.GOALS -> R.string.plan_entry_goals_about
    PlanEntry.SPLITS -> R.string.plan_entry_splits_about
    PlanEntry.REWARDS -> R.string.plan_entry_rewards_about
}
