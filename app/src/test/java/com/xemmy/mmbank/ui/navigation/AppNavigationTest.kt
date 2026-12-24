package com.xemmy.mmbank.ui.navigation

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AppNavigationTest {

    @Test fun baseRoute_stripsQueryAndPathArgs() {
        assertEquals("transactions", TabRouting.baseRoute(Routes.ACTIVITY_PATTERN))
        assertEquals("transactions", TabRouting.baseRoute(Routes.ACTIVITY_UNASSIGNED))
        assertEquals("merchant_detail", TabRouting.baseRoute(Routes.MERCHANT_DETAIL_PATTERN))
        assertEquals("rule_editor", TabRouting.baseRoute(Routes.NEW_RULE))
        assertEquals("home", TabRouting.baseRoute("home"))
        assertNull(TabRouting.baseRoute(null))
        assertNull(TabRouting.baseRoute(""))
    }

    @Test fun everyTabRootOwnsItself() {
        AppTab.values().forEach { assertEquals(it, TabRouting.tabFor(it.route)) }
    }

    @Test fun tabOrderAndLabelsAreStable() {
        assertEquals(
            listOf("Home", "Activity", "Insights", "Plan", "Accounts"),
            AppTab.values().map { it.label },
        )
        assertEquals(5, AppTab.values().map { it.route }.toSet().size)
    }

    @Test fun detailPagesKeepInsightsHighlighted() {
        assertEquals(AppTab.INSIGHTS, TabRouting.tabFor(Routes.SPENDING_DETAIL))
        assertEquals(AppTab.INSIGHTS, TabRouting.tabFor(Routes.CASH_FLOW_DETAIL))
    }

    @Test fun transactionEditorRouteBuildsAndKeepsActivityHighlighted() {
        assertEquals("transaction_editor?id=-1", Routes.transactionEditor())
        assertEquals("transaction_editor?id=42", Routes.transactionEditor(42))
        assertEquals("transaction_editor?id=-1&bill=7", Routes.transactionEditorForBill(7))
        assertEquals(AppTab.ACTIVITY, TabRouting.tabFor(Routes.transactionEditorForBill(7)))
        assertEquals(AppTab.ACTIVITY, TabRouting.tabFor(Routes.TRANSACTION_EDITOR_PATTERN))
        assertEquals(AppTab.ACTIVITY, TabRouting.tabFor(Routes.transactionEditor(7)))
    }

    @Test fun activityVariantsKeepActivityHighlighted() {
        assertEquals(AppTab.ACTIVITY, TabRouting.tabFor(Routes.ACTIVITY_PATTERN))
        assertEquals(AppTab.ACTIVITY, TabRouting.tabFor(Routes.ACTIVITY_UNASSIGNED))
        assertEquals(AppTab.ACTIVITY, TabRouting.tabFor(Routes.activityDrill("a%20b")))
        assertEquals(AppTab.ACTIVITY, TabRouting.tabFor(Routes.UNCATEGORIZED_QUEUE))
    }

    @Test fun settingsAndItsSubpagesHighlightNoTab() {
        listOf(
            Routes.SETTINGS, Routes.SETTINGS_CAPTURE, "settings_backup", "settings_ai", Routes.RULES,
            Routes.RULE_EDITOR_PATTERN, Routes.ruleEditor(7),
        ).forEach { assertNull(it, TabRouting.tabFor(it)) }
    }

    @Test fun addPaymentButtonShowsOnlyWhereThereIsNoOtherAddButton() {
        assertTrue(TabRouting.showsAddPayment(Routes.HOME))
        assertTrue(TabRouting.showsAddPayment(Routes.INSIGHTS))
        listOf(
            Routes.ACCOUNTS, Routes.ACTIVITY, Routes.ACTIVITY_PATTERN, Routes.PLAN, Routes.SETTINGS,
            Routes.BILLS, Routes.transactionEditor(), null,
        ).forEach { assertFalse("$it", TabRouting.showsAddPayment(it)) }
    }

    /** Two + buttons in one corner hide each other: a tab screen with its own must not get the shared one. */
    @Test fun noTabScreenHasTwoAddButtons() {
        val screens = listOf("src/main/java", "app/src/main/java").map(::File).first { it.isDirectory }
            .resolve("com/xemmy/mmbank/ui/screens")
        val rootScreens = mapOf(
            Routes.HOME to "dashboard/DashboardScreen.kt",
            Routes.ACTIVITY to "transactions/TransactionsScreen.kt",
            Routes.INSIGHTS to "insights/InsightsScreen.kt",
            Routes.PLAN to "plan/PlanScreen.kt",
            Routes.ACCOUNTS to "accounts/AccountsScreen.kt",
        )
        assertEquals(AppTab.values().map { it.route }.toSet(), rootScreens.keys)
        rootScreens.forEach { (route, file) ->
            val ownButton = Regex("""\bFloatingActionButton\(""").containsMatchIn(screens.resolve(file).readText())
            assertFalse("$file adds its own + and also gets the shared one", ownButton && TabRouting.showsAddPayment(route))
        }
    }

    @Test fun yearInReviewLivesUnderInsights() {
        assertEquals(AppTab.INSIGHTS, TabRouting.tabFor(Routes.YEAR_IN_REVIEW))
    }

    @Test fun accountHistoryLivesUnderAccounts() {
        assertEquals("account_history", TabRouting.baseRoute(Routes.ACCOUNT_HISTORY_PATTERN))
        assertEquals(AppTab.ACCOUNTS, TabRouting.tabFor(Routes.ACCOUNT_HISTORY_PATTERN))
        assertEquals(AppTab.ACCOUNTS, TabRouting.tabFor(Routes.accountHistory(12)))
        assertEquals("account_history/12", Routes.accountHistory(12))
        assertEquals("account_history/12?drift=true", Routes.accountHistory(12, drift = true))
        assertEquals(AppTab.ACCOUNTS, TabRouting.tabFor(Routes.accountHistory(12, drift = true)))
        assertTrue(Routes.ACCOUNT_HISTORY_PATTERN.startsWith("account_history/"))
        assertTrue(Routes.ACCOUNT_HISTORY_PATTERN.contains("{accountId}"))
    }

    @Test fun statementReconcileLivesUnderAccounts() {
        assertEquals(AppTab.ACCOUNTS, TabRouting.tabFor(Routes.STATEMENT_RECONCILE))
    }

    @Test fun searchHighlightsNoTabAndIsNotATabRoot() {
        assertNull(TabRouting.tabFor(Routes.SEARCH))
        assertTrue(!NavTransitions.isTabRoot(Routes.SEARCH))
        assertEquals(NavTransitionKind.FORWARD, NavTransitions.kind(Routes.HOME, Routes.SEARCH, false, false))
    }

    @Test fun planToolsHighlightPlan() {
        listOf(
            Routes.CASHBACK, Routes.SUBSCRIPTIONS, Routes.GOALS, Routes.BILLS, Routes.SPLITS,
            Routes.SPLITS_GROUP_PATTERN, Routes.splitsGroup(3), Routes.CATEGORIES, Routes.BUDGETS, Routes.DEBT_PLANNER,
        ).forEach { assertEquals(it, AppTab.PLAN, TabRouting.tabFor(it)) }
    }

    @Test fun insightsAccountsAndHomeChildren() {
        listOf(
            Routes.ANALYTICS, Routes.MONTHLY_REPORT, Routes.DATA_HEALTH, Routes.MONTHLY_CLOSE,
        ).forEach { assertEquals(it, AppTab.INSIGHTS, TabRouting.tabFor(it)) }
        assertEquals(AppTab.ACCOUNTS, TabRouting.tabFor(Routes.INTEGRITY_CHECK))
        assertEquals(AppTab.HOME, TabRouting.tabFor(Routes.REVIEW_TRANSACTIONS))
    }

    @Test fun sharedScreensHighlightNoTab() {
        assertNull(TabRouting.tabFor(Routes.MERCHANT_DETAIL_PATTERN))
        assertNull(TabRouting.tabFor(Routes.merchantDetail("Uber")))
        assertNull(TabRouting.tabFor(Routes.COPILOT))
        assertNull(TabRouting.tabFor("unknown_route"))
        assertNull(TabRouting.tabFor(null))
    }

    @Test fun builders() {
        assertEquals("merchant_detail/Uber%20Eats", Routes.merchantDetail("Uber%20Eats"))
        assertEquals("splits_group/42", Routes.splitsGroup(42))
        assertEquals("transactions?drill=x", Routes.activityDrill("x"))
        assertEquals("rule_editor?ruleId=9", Routes.ruleEditor(9))
        assertEquals("rule_editor?ruleId=-1", Routes.NEW_RULE)
    }

    @Test fun patternsAreConsistentWithBuilders() {
        assertTrue(Routes.ACTIVITY_PATTERN.startsWith(Routes.ACTIVITY + "?"))
        assertTrue(Routes.ACTIVITY_PATTERN.contains("{accountFilter}"))
        assertTrue(Routes.ACTIVITY_PATTERN.contains("{drill}"))
        assertTrue(Routes.ACTIVITY_UNASSIGNED.startsWith(Routes.ACTIVITY + "?accountFilter="))
        assertTrue(Routes.RULE_EDITOR_PATTERN.startsWith("rule_editor?ruleId="))
        assertTrue(Routes.MERCHANT_DETAIL_PATTERN.startsWith("merchant_detail/"))
        assertTrue(Routes.SPLITS_GROUP_PATTERN.startsWith("splits_group/"))
    }

    @Test fun crashRecoveryStartRoute() {
        assertEquals("home", TabRouting.startRoute(recoveredFromCrash = false))
        assertEquals("settings", TabRouting.startRoute(recoveredFromCrash = true))
    }

    // Stacks as the NavController holds them: the graph entry (null route) at the
    // bottom, Home as the start destination, route patterns rather than built routes.
    private fun stack(vararg routes: String?): List<String?> = listOf(null, *routes)

    @Test fun planScreenOpenedFromInsightsKeepsInsightsHighlighted() {
        listOf(Routes.SUBSCRIPTIONS, Routes.BILLS, Routes.GOALS, Routes.SPLITS, Routes.BUDGETS, Routes.CASHBACK)
            .forEach { child ->
                assertEquals(child, AppTab.INSIGHTS, TabRouting.tabForStack(stack(Routes.HOME, Routes.INSIGHTS, child)))
            }
        assertEquals(
            AppTab.INSIGHTS,
            TabRouting.tabForStack(stack(Routes.HOME, Routes.INSIGHTS, Routes.SPLITS, Routes.SPLITS_GROUP_PATTERN)),
        )
    }

    @Test fun planScreenOpenedFromPlanKeepsPlanHighlighted() {
        assertEquals(AppTab.PLAN, TabRouting.tabForStack(stack(Routes.HOME, Routes.PLAN, Routes.SUBSCRIPTIONS)))
        assertEquals(AppTab.PLAN, TabRouting.tabForStack(stack(Routes.HOME, Routes.PLAN)))
    }

    @Test fun homeChildrenHighlightHome() {
        assertEquals(AppTab.HOME, TabRouting.tabForStack(stack(Routes.HOME)))
        assertEquals(AppTab.HOME, TabRouting.tabForStack(stack(Routes.HOME, Routes.CASH_FLOW_DETAIL)))
        assertEquals(AppTab.HOME, TabRouting.tabForStack(stack(Routes.HOME, Routes.REVIEW_TRANSACTIONS)))
    }

    @Test fun tabRootOpenedFromHomeHighlightsThatTab() {
        assertEquals(AppTab.ACCOUNTS, TabRouting.tabForStack(stack(Routes.HOME, Routes.ACCOUNTS)))
        assertEquals(AppTab.ACTIVITY, TabRouting.tabForStack(stack(Routes.HOME, Routes.ACTIVITY_PATTERN)))
        assertEquals(
            AppTab.ACCOUNTS,
            TabRouting.tabForStack(stack(Routes.HOME, Routes.ACCOUNTS, Routes.ACCOUNT_HISTORY_PATTERN)),
        )
    }

    @Test fun unownedScreensStillHighlightNoTabWhateverTheStack() {
        listOf(Routes.SETTINGS, Routes.SEARCH, Routes.COPILOT, Routes.MERCHANT_DETAIL_PATTERN).forEach { top ->
            assertNull(top, TabRouting.tabForStack(stack(Routes.HOME, Routes.INSIGHTS, top)))
        }
    }

    @Test fun stackWithoutATabRootFallsBackToTheOwner() {
        // Crash-recovery start: Settings is the start destination, no tab root below.
        assertNull(TabRouting.tabForStack(stack(Routes.SETTINGS)))
        assertEquals(AppTab.PLAN, TabRouting.tabForStack(stack(Routes.SETTINGS, Routes.CATEGORIES)))
        assertNull(TabRouting.tabForStack(emptyList()))
    }

    private fun plan(tapped: AppTab, vararg routes: String?, args: List<Boolean> = emptyList()): TabTapAction =
        TabRouting.planTabTap(stack(*routes), args, tapped)

    @Test fun reTappingTheTabYouAreInPopsToItsRoot() {
        // stack(...) puts the nav graph entry at index 0, so Home is index 1.
        assertEquals(TabTapAction.PopTo(2), plan(AppTab.INSIGHTS, Routes.HOME, Routes.INSIGHTS, Routes.SUBSCRIPTIONS))
        // Settings opened from the Insights gear: tapping Insights goes back to it too.
        assertEquals(TabTapAction.PopTo(2), plan(AppTab.INSIGHTS, Routes.HOME, Routes.INSIGHTS, Routes.SETTINGS))
        assertEquals(TabTapAction.PopTo(1), plan(AppTab.HOME, Routes.HOME, Routes.REVIEW_TRANSACTIONS))
        assertEquals(
            TabTapAction.PopTo(2),
            plan(AppTab.ACTIVITY, Routes.HOME, Routes.ACTIVITY_PATTERN, Routes.TRANSACTION_EDITOR_PATTERN),
        )
    }

    @Test fun aTabTapNeverRestoresAChildScreen() {
        // Insights -> Subscriptions, then another tab and back: the tap on Plan opens Plan fresh.
        assertEquals(TabTapAction.Fresh, plan(AppTab.PLAN, Routes.HOME, Routes.INSIGHTS, Routes.SUBSCRIPTIONS))
        // Settings page opened from Home, tap Accounts: leaves Settings, no restore.
        assertEquals(TabTapAction.Fresh, plan(AppTab.ACCOUNTS, Routes.HOME, Routes.SETTINGS, "settings_backup"))
        // The crash-recovery stack has no Home: tapping Home opens it.
        assertEquals(TabTapAction.Fresh, plan(AppTab.HOME, Routes.SETTINGS))
        assertEquals(TabTapAction.Fresh, TabRouting.planTabTap(emptyList(), emptyList(), AppTab.HOME))
    }

    @Test fun aTabRootOpenedOnTopOfAnotherTabIsLeftByTappingTheFirst() {
        // Insights -> Activity drill: the old restore put [insights, transactions] straight back.
        val s = arrayOf(Routes.HOME, Routes.INSIGHTS, Routes.ACTIVITY_PATTERN)
        assertEquals(TabTapAction.PopTo(2), plan(AppTab.INSIGHTS, *s))
        assertEquals(TabTapAction.PopTo(1), plan(AppTab.HOME, *s))
        // The Activity root itself carries the drill, so tapping Activity re-opens it plain.
        assertEquals(
            TabTapAction.ResetRoot(3),
            plan(AppTab.ACTIVITY, *s, args = listOf(false, false, false, true)),
        )
    }

    @Test fun aFilteredActivityIsResetByTappingActivity() {
        // Home -> Unassigned opens transactions?accountFilter=unassigned.
        val args = listOf(false, false, true)
        assertEquals(TabTapAction.ResetRoot(2), plan(AppTab.ACTIVITY, Routes.HOME, Routes.ACTIVITY_PATTERN, args = args))
        // A child screen above the filtered root still resets it (the root is below the editor).
        assertEquals(
            TabTapAction.ResetRoot(2),
            plan(
                AppTab.ACTIVITY, Routes.HOME, Routes.ACTIVITY_PATTERN, Routes.TRANSACTION_EDITOR_PATTERN,
                args = listOf(false, false, true, false),
            ),
        )
        // An unfiltered Activity root is simply popped to / stayed on.
        assertEquals(TabTapAction.Stay, plan(AppTab.ACTIVITY, Routes.HOME, Routes.ACTIVITY_PATTERN, args = listOf(false, false, false)))
    }

    @Test fun tappingTheTabYouAreOnItsRootDoesNothing() {
        assertEquals(TabTapAction.Stay, plan(AppTab.INSIGHTS, Routes.HOME, Routes.INSIGHTS))
        assertEquals(TabTapAction.Stay, plan(AppTab.HOME, Routes.HOME))
        // A short args list (an entry with no arguments bundle) counts as no filter.
        assertEquals(TabTapAction.Stay, plan(AppTab.PLAN, Routes.HOME, Routes.PLAN, args = listOf(false)))
    }

    @Test fun sortingScreensStayUnderHome() {
        assertEquals(AppTab.HOME, TabRouting.tabFor(Routes.SORT_BACKLOG))
        assertEquals(AppTab.HOME, TabRouting.tabFor(Routes.SORT_COVERAGE))
    }

    @Test fun everyScreenIsOwnedByATabOrDeliberatelyNot() {
        // Plain destinations only: patterns, builders' prefixes and query variants are covered elsewhere.
        val deliberatelyUnowned = setOf(
            Routes.SETTINGS, Routes.SETTINGS_CAPTURE, Routes.SEARCH, Routes.COPILOT, Routes.RULES,
        )
        val plain = Routes::class.java.declaredFields
            .filter { java.lang.reflect.Modifier.isStatic(it.modifiers) && it.type == String::class.java }
            .filter { !it.name.endsWith("_PATTERN") }
            .map { it.get(null) as String }
            .filter { '?' !in it && '/' !in it }
        assertTrue("expected the plain Routes constants", plain.size > 20)
        val orphaned = plain.filter { TabRouting.tabFor(it) == null && it !in deliberatelyUnowned }
        assertTrue("screens that no tab owns and nobody listed as unowned: $orphaned", orphaned.isEmpty())
    }

    @Test fun transitionKinds() {
        val k = { f: String?, t: String?, pop: Boolean, rm: Boolean -> NavTransitions.kind(f, t, pop, rm) }
        assertEquals(NavTransitionKind.TAB_SWITCH, k(Routes.HOME, Routes.ACTIVITY_PATTERN, false, false))
        assertEquals(NavTransitionKind.TAB_SWITCH, k(Routes.PLAN, Routes.HOME, true, false))
        assertEquals(NavTransitionKind.FORWARD, k(Routes.INSIGHTS, Routes.GOALS, false, false))
        assertEquals(NavTransitionKind.BACK, k(Routes.GOALS, Routes.INSIGHTS, true, false))
        assertEquals(NavTransitionKind.FORWARD, k(Routes.HOME, Routes.merchantDetail("Uber"), false, false))
        assertEquals(NavTransitionKind.NONE, k(Routes.HOME, Routes.ACTIVITY, false, true))
        assertEquals(NavTransitionKind.NONE, k(Routes.ACTIVITY_PATTERN, Routes.ACTIVITY_UNASSIGNED, false, false))
        assertEquals(NavTransitionKind.NONE, k(null, Routes.HOME, false, false))
        assertEquals(NavTransitionKind.FORWARD, k(Routes.HOME, Routes.SETTINGS, false, false))
        assertTrue(NavTransitions.isTabRoot(Routes.PLAN))
        assertTrue(!NavTransitions.isTabRoot(Routes.SETTINGS))
        assertTrue(NavTransitions.isTabRoot(Routes.ACTIVITY_UNASSIGNED))
        assertTrue(!NavTransitions.isTabRoot(Routes.GOALS))
    }
}

class AdaptiveLayoutTest {
    @Test fun compactWidthsUseBottomBar() {
        assertEquals(NavChrome.BOTTOM_BAR, AdaptiveLayout.chrome(360))
        assertEquals(NavChrome.BOTTOM_BAR, AdaptiveLayout.chrome(599))
    }

    @Test fun mediumAndWiderUseRail() {
        assertEquals(NavChrome.RAIL, AdaptiveLayout.chrome(600))
        assertEquals(NavChrome.RAIL, AdaptiveLayout.chrome(1280))
    }

    @Test fun contentWidthIsCapped() {
        assertEquals(360, AdaptiveLayout.contentWidthDp(360))
        assertEquals(640, AdaptiveLayout.contentWidthDp(640))
        assertEquals(640, AdaptiveLayout.contentWidthDp(1200))
        assertEquals(0, AdaptiveLayout.contentWidthDp(-5))
    }

    @Test fun payLaterRoutesKeepThePlanTabHighlighted() {
        assertEquals("pay_later_detail/9", Routes.payLaterDetail(9))
        assertEquals("pay_later_editor?planId=-1&txId=-1", Routes.payLaterEditor())
        assertEquals("pay_later_editor?planId=4&txId=-1", Routes.payLaterEditor(planId = 4))
        assertEquals("pay_later_editor?planId=-1&txId=12", Routes.payLaterEditor(fromTransactionId = 12))
        assertEquals(AppTab.PLAN, TabRouting.tabFor(Routes.PAY_LATER))
        assertEquals(AppTab.PLAN, TabRouting.tabFor(Routes.PAY_LATER_DETAIL_PATTERN))
        assertEquals(AppTab.PLAN, TabRouting.tabFor(Routes.payLaterDetail(9)))
        assertEquals(AppTab.PLAN, TabRouting.tabFor(Routes.PAY_LATER_EDITOR_PATTERN))
        assertEquals(AppTab.PLAN, TabRouting.tabFor(Routes.payLaterEditor(fromTransactionId = 12)))
    }

    @Test
    fun `every tab root maps to its own title`() {
        AppTab.values().forEach { assertEquals(it, TabRouting.tabFor(it.route)) }
        assertEquals("Insights", TabRouting.tabFor(Routes.INSIGHTS)?.label)
    }

    @Test
    fun `fab clearance clears the fab with its margin and a gap`() {
        assertTrue(com.xemmy.mmbank.ui.theme.MMSpacing.fabClearance.value >= 56f + 16f)
    }

    @Test fun aReportCanBeOpenedOnOneMonth() {
        val december = java.time.YearMonth.of(2026, 12)
        val january = java.time.YearMonth.of(2027, 1)
        assertEquals("monthly_report?month=2026-12", Routes.monthlyReport(december))
        assertTrue(Routes.MONTHLY_REPORT_PATTERN.endsWith("month={month}"))
        assertEquals(AppTab.INSIGHTS, TabRouting.tabFor(Routes.MONTHLY_REPORT_PATTERN))
        assertEquals(AppTab.INSIGHTS, TabRouting.tabFor(Routes.monthlyReport(december)))
        assertEquals(december, Routes.reportMonth("2026-12", january))
        // No month, a wrong one or one still to come: the running month.
        listOf(null, "", "december", "2026-13", "2027-02").forEach { assertEquals(null, Routes.reportMonth(it, january)) }
    }

    @Test fun aSubscriptionsPageKeepsThePlanTabHighlighted() {
        assertEquals("subscription_detail/7", Routes.subscriptionDetail(7))
        assertEquals(AppTab.PLAN, TabRouting.tabFor(Routes.SUBSCRIPTION_DETAIL_PATTERN))
        assertEquals(AppTab.PLAN, TabRouting.tabFor(Routes.subscriptionDetail(7)))
    }
}
