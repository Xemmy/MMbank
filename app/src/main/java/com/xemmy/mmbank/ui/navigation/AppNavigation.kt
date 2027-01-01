package com.xemmy.mmbank.ui.navigation

import java.time.YearMonth

/**
 * Pure route model for the app's single NavHost (Improvement Plan Phase 3 /
 * delivery step 5). No Android or Compose types here, so route strings, tab
 * ownership and the crash-recovery start rule are unit-testable on the JVM.
 *
 * Builders take already URI-encoded arguments: the caller applies
 * `Uri.encode` (android.net) so this file stays framework-free.
 */
object Routes {
    // Tab roots
    const val HOME = "home"
    const val ACTIVITY = "transactions"
    const val INSIGHTS = "insights"
    const val PLAN = "plan"
    const val ACCOUNTS = "accounts"
    const val SETTINGS = "settings"

    // Patterns registered with composable(route = ...)
    const val ACTIVITY_PATTERN = "transactions?accountFilter={accountFilter}&drill={drill}"
    const val MERCHANT_DETAIL_PATTERN = "merchant_detail/{merchant}"
    const val SPLITS_GROUP_PATTERN = "splits_group/{groupId}"
    const val RULE_EDITOR_PATTERN = "rule_editor?ruleId={ruleId}"
    const val TRANSACTION_EDITOR_PATTERN = "transaction_editor?id={id}&bill={bill}"
    const val MONTHLY_REPORT_PATTERN = "monthly_report?month={month}"
    const val ACCOUNT_HISTORY_PATTERN = "account_history/{accountId}?drift={drift}"

    // Plain destinations
    const val UNCATEGORIZED_QUEUE = "uncategorized_queue"
    const val REVIEW_TRANSACTIONS = "review_transactions"
    const val SORT_BACKLOG = "sort_backlog"
    const val SORT_COVERAGE = "sort_coverage"
    const val INTEGRITY_CHECK = "integrity_check"
    const val ANALYTICS = "analytics"
    const val SPENDING_DETAIL = "spending_detail"
    const val CASH_FLOW_DETAIL = "cash_flow_detail"
    const val DEBT_PLANNER = "debt_planner"
    const val CASHBACK = "cashback"
    const val SUBSCRIPTIONS = "subscriptions"
    const val GOALS = "goals"
    const val BILLS = "bills"
    const val SPLITS = "splits"
    const val CATEGORIES = "categories"
    const val BUDGETS = "budgets"
    const val MONTHLY_REPORT = "monthly_report"
    const val COPILOT = "copilot"
    const val ADVICE = "advice"
    const val DATA_HEALTH = "data_health"
    const val MONTHLY_CLOSE = "monthly_close"
    const val RULES = "rules"
    const val SETTINGS_CAPTURE = "settings_capture"
    const val SEARCH = "search"
    const val STATEMENT_RECONCILE = "statement_reconcile"
    const val YEAR_IN_REVIEW = "year_in_review"
    const val UPCOMING = "upcoming_payments"
    const val SUBSCRIPTION_DETAIL_PATTERN = "subscription_detail/{subscriptionId}"
    const val PAY_LATER = "pay_later"
    const val PAY_LATER_DETAIL_PATTERN = "pay_later_detail/{planId}"
    const val PAY_LATER_EDITOR_PATTERN = "pay_later_editor?planId={planId}&txId={txId}"

    /** Activity, pre-filtered to transactions that belong to no account. */
    const val ACTIVITY_UNASSIGNED = "transactions?accountFilter=unassigned"

    const val NEW_RULE = "rule_editor?ruleId=-1"

    /** [encodedMerchant] must already be URI-encoded. */
    fun merchantDetail(encodedMerchant: String) = "merchant_detail/$encodedMerchant"

    fun splitsGroup(groupId: Long) = "splits_group/$groupId"

    /** [drift] opens it narrowed to when the account's balance difference appeared (see DriftWindow). */
    fun accountHistory(accountId: Long, drift: Boolean = false) =
        "account_history/$accountId" + if (drift) "?drift=true" else ""

    /** The report of one [month]; the plain [MONTHLY_REPORT] opens on the month running now. */
    fun monthlyReport(month: YearMonth) = "monthly_report?month=$month"

    /** The month a report route asks for; null (the running month) when it names none, a wrong one or one still to come. */
    fun reportMonth(arg: String?, thisMonth: YearMonth): YearMonth? =
        arg?.takeIf { it.isNotBlank() }
            ?.let { runCatching { YearMonth.parse(it) }.getOrNull() }
            ?.takeIf { it <= thisMonth }

    /** [encodedDrill] must already be URI-encoded. */
    fun activityDrill(encodedDrill: String) = "transactions?drill=$encodedDrill"

    /** The full-screen add/edit page; no id (or a non-positive one) means a new transaction. */
    fun transactionEditor(id: Long? = null) = "transaction_editor?id=${id ?: -1}"

    /** A new transaction prefilled from a bill ("Log payment"); saving it also marks the bill paid. */
    fun transactionEditorForBill(billId: Long) = "transaction_editor?id=-1&bill=$billId"

    fun subscriptionDetail(subscriptionId: Long) = "subscription_detail/$subscriptionId"
    fun payLaterDetail(planId: Long) = "pay_later_detail/$planId"

    /** A new plan; [fromTransactionId] prefills it from a captured purchase ("Split with Pay Later"). */
    fun payLaterEditor(planId: Long? = null, fromTransactionId: Long? = null) =
        "pay_later_editor?planId=${planId ?: -1}&txId=${fromTransactionId ?: -1}"

    fun ruleEditor(ruleId: Long) = "rule_editor?ruleId=$ruleId"
}

/** The bottom-bar destinations, in display order. */
enum class AppTab(val route: String, val label: String) {
    HOME(Routes.HOME, "Home"),
    ACTIVITY(Routes.ACTIVITY, "Activity"),
    INSIGHTS(Routes.INSIGHTS, "Insights"),
    PLAN(Routes.PLAN, "Plan"),
    ACCOUNTS(Routes.ACCOUNTS, "Accounts"),
}

object TabRouting {

    /**
     * Route with its query string and path arguments removed, so
     * "transactions?accountFilter={accountFilter}&drill={drill}" and
     * "merchant_detail/Uber" reduce to "transactions" and "merchant_detail".
     */
    fun baseRoute(route: String?): String? =
        route?.substringBefore('?')?.substringBefore('/')?.takeIf { it.isNotEmpty() }

    /** Destinations and the tab that should stay highlighted while they are open. */
    private val ownerByBaseRoute: Map<String, AppTab> = mapOf(
        Routes.HOME to AppTab.HOME,
        Routes.REVIEW_TRANSACTIONS to AppTab.HOME,
        Routes.SORT_BACKLOG to AppTab.HOME,
        Routes.SORT_COVERAGE to AppTab.HOME,
        Routes.ACTIVITY to AppTab.ACTIVITY,
        Routes.UNCATEGORIZED_QUEUE to AppTab.ACTIVITY,
        "transaction_editor" to AppTab.ACTIVITY,
        Routes.INSIGHTS to AppTab.INSIGHTS,
        Routes.CASHBACK to AppTab.PLAN,
        Routes.ANALYTICS to AppTab.INSIGHTS,
        Routes.SPENDING_DETAIL to AppTab.INSIGHTS,
        Routes.CASH_FLOW_DETAIL to AppTab.INSIGHTS,
        Routes.SUBSCRIPTIONS to AppTab.PLAN,
        "subscription_detail" to AppTab.PLAN,
        Routes.GOALS to AppTab.PLAN,
        Routes.BILLS to AppTab.PLAN,
        Routes.SPLITS to AppTab.PLAN,
        "splits_group" to AppTab.PLAN,
        Routes.CATEGORIES to AppTab.PLAN,
        Routes.BUDGETS to AppTab.PLAN,
        Routes.MONTHLY_REPORT to AppTab.INSIGHTS,
        Routes.ADVICE to AppTab.INSIGHTS,
        Routes.DATA_HEALTH to AppTab.INSIGHTS,
        Routes.MONTHLY_CLOSE to AppTab.INSIGHTS,
        Routes.YEAR_IN_REVIEW to AppTab.INSIGHTS,
        Routes.UPCOMING to AppTab.PLAN,
        Routes.PAY_LATER to AppTab.PLAN,
        "pay_later_detail" to AppTab.PLAN,
        "pay_later_editor" to AppTab.PLAN,
        Routes.ACCOUNTS to AppTab.ACCOUNTS,
        "account_history" to AppTab.ACCOUNTS,
        Routes.DEBT_PLANNER to AppTab.PLAN,
        Routes.INTEGRITY_CHECK to AppTab.ACCOUNTS,
        Routes.STATEMENT_RECONCILE to AppTab.ACCOUNTS,
        Routes.PLAN to AppTab.PLAN,
    )

    /**
     * Which tab owns [route], or null when none should be highlighted
     * (merchant detail, Copilot and everything under Settings, which is
     * reached from the gear on each tab root rather than from the bar).
     */
    fun tabFor(route: String?): AppTab? {
        val base = baseRoute(route) ?: return null
        return ownerByBaseRoute[base]
    }

    /** Index of the tab root nearest the top of [stackRoutes] (bottom first), or -1. */
    private fun nearestTabRootIndex(stackRoutes: List<String?>): Int =
        stackRoutes.indexOfLast { NavTransitions.isTabRoot(it) }

    /**
     * The tab to highlight for a whole back stack ([stackRoutes], bottom first,
     * route patterns as the NavController holds them). A screen owned by some
     * tab lights up the tab the user is actually in — the nearest tab root below
     * it — so Insights → Subscriptions keeps Insights lit instead of jumping to
     * Plan. Screens [tabFor] leaves unowned (Settings, Search, Copilot, merchant
     * detail) still highlight nothing; a stack with no tab root (the crash-
     * recovery start on Settings) falls back to [tabFor].
     */
    fun tabForStack(stackRoutes: List<String?>): AppTab? {
        val owner = tabFor(stackRoutes.lastOrNull()) ?: return null
        val rootIndex = nearestTabRootIndex(stackRoutes)
        return if (rootIndex >= 0) tabFor(stackRoutes[rootIndex]) ?: owner else owner
    }

    /**
     * What a tap on [tapped] in the bottom bar / rail does, given the back stack
     * ([stackRoutes], bottom first, route patterns as the NavController holds
     * them) and, parallel to it, whether each entry carries a filter or drill
     * argument ([entryHasArgs]; missing entries count as none).
     *
     * A tab tap always ends on that tab's plain root, never on a child screen
     * that tab happened to hold last. The old rule saved and restored each
     * tab's stack, so tapping Insights after Insights -> Activity (drill) put
     * the same screen straight back, and Home -> Unassigned kept the filter
     * when Activity was tapped.
     */
    fun planTabTap(
        stackRoutes: List<String?>,
        entryHasArgs: List<Boolean>,
        tapped: AppTab,
    ): TabTapAction {
        val rootIndex = stackRoutes.indexOfLast { baseRoute(it) == tapped.route }
        if (rootIndex < 0) return TabTapAction.Fresh
        // A root that carries a filter is not "the root": re-open it plain.
        if (entryHasArgs.getOrElse(rootIndex) { false }) return TabTapAction.ResetRoot(rootIndex)
        return if (rootIndex == stackRoutes.lastIndex) TabTapAction.Stay else TabTapAction.PopTo(rootIndex)
    }

    /**
     * Whether the app-wide "add a payment" + shows on [route]. Only on tab roots without a + of
     * their own: Activity adds a payment and Accounts adds an account from the same corner, and
     * two buttons there hide each other (on Accounts the payment one won, so no account could be
     * added from its +).
     */
    fun showsAddPayment(route: String?): Boolean = baseRoute(route) in ADD_PAYMENT_ROOTS

    private val ADD_PAYMENT_ROOTS = setOf(Routes.HOME, Routes.INSIGHTS)

    /**
     * Crash-loop breaker: after a crash, skip Home (the prime suspect) and
     * open Settings, where Diagnostics and Backup are still reachable.
     */
    fun startRoute(recoveredFromCrash: Boolean): String =
        if (recoveredFromCrash) Routes.SETTINGS else Routes.HOME
}

/** The outcome of tapping a tab; see [TabRouting.planTabTap]. */
sealed interface TabTapAction {
    /** Already on this tab's plain root: nothing to do. */
    data object Stay : TabTapAction

    /** The tab's root is in the stack: pop back to the entry at [index], keeping it. */
    data class PopTo(val index: Int) : TabTapAction

    /** The tab's root at [index] carries a filter / drill: pop it and open the plain root. */
    data class ResetRoot(val index: Int) : TabTapAction

    /** The tab's root is not in the stack: open it fresh above Home. */
    data object Fresh : TabTapAction
}

/** How a navigation step should animate. */
enum class NavTransitionKind {
    /** Between two tab roots: a short fade-through, no spatial movement. */
    TAB_SWITCH,

    /** Into a child screen: slides in from the end edge. */
    FORWARD,

    /** Back out of a child screen: slides toward the end edge. */
    BACK,

    /** Reduce-motion, or the same destination: no animation. */
    NONE,
}

object NavTransitions {
    const val FADE_MILLIS = 150
    const val SLIDE_MILLIS = 280

    private val tabRoots: Set<String> = AppTab.values().map { it.route }.toSet()

    fun isTabRoot(route: String?): Boolean = TabRouting.baseRoute(route) in tabRoots

    /**
     * Animation for moving from [from] to [to]. [isPop] is true when the
     * step is a back navigation. Tab root to tab root is a fade-through; any
     * step involving a child screen slides; reduce-motion disables it all.
     */
    fun kind(from: String?, to: String?, isPop: Boolean, reduceMotion: Boolean): NavTransitionKind {
        if (reduceMotion) return NavTransitionKind.NONE
        val a = TabRouting.baseRoute(from)
        val b = TabRouting.baseRoute(to)
        if (a == null || b == null || a == b) return NavTransitionKind.NONE
        if (isTabRoot(a) && isTabRoot(b)) return NavTransitionKind.TAB_SWITCH
        return if (isPop) NavTransitionKind.BACK else NavTransitionKind.FORWARD
    }
}

/** Which navigation chrome to show for a given window width. */
enum class NavChrome { BOTTOM_BAR, RAIL }

/** Pure width rules for adaptive layouts (Phase 3.3), unit-testable on the JVM. */
object AdaptiveLayout {
    /** Material "medium" window width starts here; below it is compact. */
    const val RAIL_MIN_WIDTH_DP = 600

    /** Readable content width: wider windows centre the content instead of stretching it. */
    const val CONTENT_MAX_WIDTH_DP = 640

    fun chrome(widthDp: Int): NavChrome =
        if (widthDp >= RAIL_MIN_WIDTH_DP) NavChrome.RAIL else NavChrome.BOTTOM_BAR

    /** Width the content column actually gets, given the room left after the chrome. */
    fun contentWidthDp(availableDp: Int): Int = availableDp.coerceIn(0, CONTENT_MAX_WIDTH_DP)
}
