package com.xemmy.mmbank.ui.screens.plan

import com.xemmy.mmbank.ui.navigation.Routes

/**
 * The Plan hub's sections, in screen order (0.183.0). [OVERVIEW] is the summary at the top and has
 * no heading; the others are headed on screen (`PlanScreen`'s `headingRes`).
 */
enum class PlanGroup { OVERVIEW, GOING_OUT, SAVING }

/**
 * One tool on the Plan hub. [route] is the NavHost destination it opens. The entries are listed in
 * screen order, each group's tools together (`PlanHubTest.groupsAreContiguous`).
 */
enum class PlanEntry(val route: String, val title: String, val subtitle: String, val group: PlanGroup) {
    UPCOMING(Routes.UPCOMING, "Upcoming payments", "Bills, subscriptions and card dues in one list", PlanGroup.OVERVIEW),
    BUDGETS(Routes.BUDGETS, "Budgets", "Set a monthly limit per category and see how much is used", PlanGroup.GOING_OUT),
    BILLS(Routes.BILLS, "Bills", "Recurring bills and what's due soon", PlanGroup.GOING_OUT),
    SUBSCRIPTIONS(Routes.SUBSCRIPTIONS, "Subscriptions", "Recurring charges the app has detected", PlanGroup.GOING_OUT),
    PAY_LATER(Routes.PAY_LATER, "Pay Later", "Tabby-style split purchases and what's due next", PlanGroup.GOING_OUT),
    DEBT(Routes.DEBT_PLANNER, "Debt payoff", "Plan the fastest or cheapest way out", PlanGroup.GOING_OUT),
    GOALS(Routes.GOALS, "Goals", "Savings targets and progress", PlanGroup.SAVING),
    SPLITS(Routes.SPLITS, "Splits", "Shared expenses and who owes whom", PlanGroup.SAVING),
    REWARDS(Routes.CASHBACK, "Rewards", "Cashback earned across your cards", PlanGroup.SAVING),
    ;

    companion object {
        /** The hub's sections in screen order, each with its tools; empty groups are left out. */
        fun grouped(): List<Pair<PlanGroup, List<PlanEntry>>> =
            PlanGroup.entries.map { group -> group to PlanEntry.entries.filter { it.group == group } }
                .filter { it.second.isNotEmpty() }
    }
}
