package com.xemmy.mmbank.ui.screens.advice

import com.xemmy.mmbank.domain.advice.AdviceAction
import com.xemmy.mmbank.domain.layout.HomeSections
import com.xemmy.mmbank.domain.layout.InsightsSections
import com.xemmy.mmbank.domain.layout.ScreenLayoutCodec
import com.xemmy.mmbank.ui.navigation.AppTab
import com.xemmy.mmbank.ui.navigation.Routes
import com.xemmy.mmbank.ui.navigation.TabRouting
import com.xemmy.mmbank.ui.screens.search.SearchDestinations
import com.xemmy.mmbank.ui.screens.settings.SettingsEntry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AdviceRoutesTest {

    @Test
    fun `every action has a destination except none`() {
        AdviceAction.entries.forEach { action ->
            val route = AdviceRoutes.routeFor(action)
            if (action == AdviceAction.NONE) assertNull(route) else assertTrue(action.name, !route.isNullOrBlank())
        }
    }

    @Test
    fun `actions go where they say`() {
        assertEquals(Routes.REVIEW_TRANSACTIONS, AdviceRoutes.routeFor(AdviceAction.REVIEW_TRANSACTIONS))
        assertEquals(Routes.ACTIVITY_UNASSIGNED, AdviceRoutes.routeFor(AdviceAction.UNASSIGNED_ACTIVITY))
        assertEquals(Routes.DEBT_PLANNER, AdviceRoutes.routeFor(AdviceAction.DEBT_PLANNER))
        assertEquals(Routes.GOALS, AdviceRoutes.routeFor(AdviceAction.CREATE_EMERGENCY_GOAL))
        assertEquals("settings_money_profile", AdviceRoutes.routeFor(AdviceAction.MONEY_PROFILE))
        assertEquals("settings_backup", AdviceRoutes.routeFor(AdviceAction.BACKUP))
    }

    @Test
    fun `the advice screen belongs to Insights and is searchable`() {
        assertEquals(AppTab.INSIGHTS, TabRouting.tabFor(Routes.ADVICE))
        assertEquals(AppTab.INSIGHTS, TabRouting.tabForStack(listOf(null, Routes.HOME, Routes.INSIGHTS, Routes.ADVICE)))
        assertTrue(SearchDestinations.all().any { it.route == Routes.ADVICE })
        assertTrue(SearchDestinations.all().any { it.route == SettingsEntry.MONEY_PROFILE.route })
    }

    @Test
    fun `the new boxes slot in after their neighbours in a layout saved before they existed`() {
        val oldHome = "weekly_digest,net_worth,financial_health,month_card,accounts,cards_due,unassigned,crypto,recent|"
        val home = ScreenLayoutCodec.decode(oldHome, HomeSections.specs)
        assertEquals(home.order.indexOf(HomeSections.FINANCIAL_HEALTH) + 1, home.order.indexOf(HomeSections.NEXT_STEP))
        assertFalse(HomeSections.NEXT_STEP in home.hidden)

        val oldInsights = "period_tiles,insights_card,net_worth_trend,goal_card|"
        val insights = ScreenLayoutCodec.decode(oldInsights, InsightsSections.specs)
        assertEquals(insights.order.indexOf(InsightsSections.INSIGHTS_CARD) + 1, insights.order.indexOf(InsightsSections.ADVICE))
    }
}
