package com.xemmy.mmbank.ui.screens.advice

import com.xemmy.mmbank.domain.advice.AdviceAction
import com.xemmy.mmbank.ui.navigation.Routes
import com.xemmy.mmbank.ui.screens.settings.SettingsEntry

/** Where an advice card's button goes. Kept apart from the domain so it knows no navigation. */
object AdviceRoutes {

    /** The destination for [action]; null when there is nowhere to go (or the screen handles it itself). */
    fun routeFor(action: AdviceAction): String? = when (action) {
        AdviceAction.REVIEW_TRANSACTIONS -> Routes.REVIEW_TRANSACTIONS
        AdviceAction.CATEGORIES -> Routes.CATEGORIES
        AdviceAction.UNASSIGNED_ACTIVITY -> Routes.ACTIVITY_UNASSIGNED
        AdviceAction.CAPTURE_SETTINGS -> Routes.SETTINGS_CAPTURE
        AdviceAction.BACKUP -> SettingsEntry.BACKUP.route
        AdviceAction.UPCOMING_PAYMENTS -> Routes.UPCOMING
        AdviceAction.ACCOUNTS -> Routes.ACCOUNTS
        AdviceAction.DEBT_PLANNER -> Routes.DEBT_PLANNER
        AdviceAction.GOALS -> Routes.GOALS
        AdviceAction.CREATE_EMERGENCY_GOAL -> Routes.GOALS
        AdviceAction.BUDGETS -> Routes.BUDGETS
        AdviceAction.PAY_LATER -> Routes.PAY_LATER
        AdviceAction.MONEY_PROFILE -> SettingsEntry.MONEY_PROFILE.route
        AdviceAction.DUPLICATES -> Routes.ACTIVITY
        AdviceAction.BILLS -> Routes.BILLS
        AdviceAction.SUBSCRIPTIONS -> Routes.SUBSCRIPTIONS
        AdviceAction.INTEGRITY -> Routes.INTEGRITY_CHECK
        AdviceAction.MONTHLY_REPORT -> Routes.MONTHLY_REPORT
        AdviceAction.MONTHLY_CLOSE -> Routes.MONTHLY_CLOSE
        AdviceAction.DATA_HEALTH -> Routes.DATA_HEALTH
        AdviceAction.NONE -> null
    }
}
