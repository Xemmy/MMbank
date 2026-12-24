package com.xemmy.mmbank.ui.navigation

import com.xemmy.mmbank.domain.notify.AlertKind

/**
 * Where a tap on an alert lands (J1, 0.158.0). Pure, like the rest of this package.
 *
 * MainActivity is the exported launcher, so any app can start it with any extras: only a known
 * [AlertKind] name maps to a screen, and a route string is never read from the intent. Tab roots
 * are never returned (a jump to a tab goes through the bar's `onTabClick`); alerts about the day
 * or the week open the app on its start screen, Home, which already shows them.
 */
object AlertRoutes {
    const val EXTRA_KIND = "com.xemmy.mmbank.extra.ALERT_KIND"
    const val EXTRA_ID = "com.xemmy.mmbank.extra.ALERT_ID"

    /** The screen an alert of [kind] opens, or null to stay on the start screen. */
    fun routeFor(kind: AlertKind, id: Long? = null): String? = when (kind) {
        AlertKind.BILL -> Routes.BILLS
        // The card, loan, subscription or purchase itself when the alert says which one.
        AlertKind.CARD_DUE, AlertKind.LOAN_DUE -> row(id)?.let(Routes::accountHistory) ?: Routes.UPCOMING
        AlertKind.PAY_LATER_DUE -> row(id)?.let(Routes::payLaterDetail) ?: Routes.UPCOMING
        AlertKind.DAILY_BUDGET, AlertKind.CATEGORY_CAP -> Routes.BUDGETS
        AlertKind.SUBSCRIPTION -> row(id)?.let(Routes::subscriptionDetail) ?: Routes.SUBSCRIPTIONS
        // The flagged charge itself; the editor closes on its own if the row was deleted since.
        AlertKind.UNUSUAL_CHARGE -> row(id)?.let { Routes.transactionEditor(it) }
        AlertKind.PAYDAY -> Routes.ADVICE
        // A payment still without a category: the Review list, where it sits with its suggestions.
        AlertKind.NEW_PAYMENT -> Routes.REVIEW_TRANSACTIONS
        AlertKind.WEEKLY_DIGEST, AlertKind.SPEND_DAY -> null
    }

    private fun row(id: Long?): Long? = id?.takeIf { it > 0 }

    /** From a launch intent's extras: a missing or unknown kind opens the start screen. */
    fun routeFor(kindName: String?, id: Long?): String? =
        AlertKind.fromName(kindName)?.let { routeFor(it, id) }
}
