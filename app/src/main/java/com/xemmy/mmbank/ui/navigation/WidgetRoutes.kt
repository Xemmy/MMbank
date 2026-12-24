package com.xemmy.mmbank.ui.navigation

/** What a tap on a home-screen widget opens. The intent carries only this name; see [WidgetRoutes]. */
enum class WidgetTap { HOME, BUDGETS, SPENDING, UNCATEGORIZED }

/**
 * Where a tap on a widget lands (0.200.0). Same rules as [AlertRoutes]: MainActivity is exported,
 * so only a known name maps to a screen, never a route from the intent, and never a tab root.
 */
object WidgetRoutes {
    const val EXTRA_TAP = "com.xemmy.mmbank.extra.WIDGET_TAP"

    /** The screen [tap] opens, or null to open the app where it is (Home on a fresh start). */
    fun routeFor(tap: WidgetTap): String? = when (tap) {
        WidgetTap.HOME -> null
        WidgetTap.BUDGETS -> Routes.BUDGETS
        WidgetTap.SPENDING -> Routes.SPENDING_DETAIL
        WidgetTap.UNCATEGORIZED -> Routes.UNCATEGORIZED_QUEUE
    }

    fun routeFor(tapName: String?): String? =
        WidgetTap.entries.firstOrNull { it.name == tapName }?.let(::routeFor)
}

/**
 * A screen something outside the app asked for: a tapped alert or widget. Compared by identity,
 * so a second tap on the same one counts as a new request.
 *
 * [aboutOwnData]: an alert is always about the user's own payments, also while the app shows the
 * Demo mode data, where its screen would be empty or about something else ([opensIn]). A widget
 * shows the same side as the app.
 */
class OpenRequest(val route: String, val aboutOwnData: Boolean = false) {

    /** False when the screen can't show what was tapped, because the app shows the Demo mode data. */
    fun opensIn(demo: Boolean): Boolean = !(demo && aboutOwnData)

    companion object {
        /** From the extras of the intent that opened the app; null opens it where it is. */
        fun from(alertKind: String?, alertId: Long?, widgetTap: String?): OpenRequest? =
            WidgetRoutes.routeFor(widgetTap)?.let { OpenRequest(it) }
                ?: AlertRoutes.routeFor(alertKind, alertId)?.let { OpenRequest(it, aboutOwnData = true) }
    }
}
