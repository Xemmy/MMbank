package com.xemmy.mmbank.ui.navigation

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WidgetRoutesTest {

    @Test fun eachWidgetOpensItsScreen() {
        assertEquals(Routes.BUDGETS, WidgetRoutes.routeFor(WidgetTap.BUDGETS))
        assertEquals(Routes.SPENDING_DETAIL, WidgetRoutes.routeFor(WidgetTap.SPENDING))
        assertEquals(Routes.UNCATEGORIZED_QUEUE, WidgetRoutes.routeFor(WidgetTap.UNCATEGORIZED))
        assertNull(WidgetRoutes.routeFor(WidgetTap.HOME))
    }

    @Test fun everyRouteIsOwnedByATabAndIsNotATabRoot() {
        for (tap in WidgetTap.entries) {
            val route = WidgetRoutes.routeFor(tap) ?: continue
            assertNotNull("$tap opens $route, which no tab owns", TabRouting.tabFor(route))
            assertFalse("$tap jumps straight to the tab root $route", NavTransitions.isTabRoot(route))
        }
    }

    @Test fun onlyAKnownNameOpensAScreen() {
        assertEquals(Routes.BUDGETS, WidgetRoutes.routeFor("BUDGETS"))
        assertNull(WidgetRoutes.routeFor("budgets"))
        assertNull(WidgetRoutes.routeFor(Routes.SETTINGS_CAPTURE))
        assertNull(WidgetRoutes.routeFor(null as String?))
    }

    @Test fun whatOpenedTheAppDecidesTheScreen() {
        assertEquals(Routes.BILLS, OpenRequest.from("BILL", null, null)?.route)
        assertEquals("transaction_editor?id=5", OpenRequest.from("UNUSUAL_CHARGE", 5L, null)?.route)
        assertEquals(Routes.SPENDING_DETAIL, OpenRequest.from(null, null, "SPENDING")?.route)
        assertNull(OpenRequest.from(null, null, null))
        assertNull(OpenRequest.from("settings", null, "HOME"))
    }

    /** An alert is about a real payment, which Demo mode hides; a widget shows what the app shows. */
    @Test fun inDemoModeOnlyAWidgetOpensItsScreen() {
        val alert = OpenRequest.from("BILL", 5L, null)!!
        val widget = OpenRequest.from(null, null, "BUDGETS")!!
        assertFalse(alert.opensIn(demo = true))
        assertTrue(alert.opensIn(demo = false))
        assertTrue(widget.opensIn(demo = true))
        assertTrue(widget.opensIn(demo = false))
    }

    @Test fun aSecondTapIsANewRequest() {
        assertNotEquals(OpenRequest.from("BILL", null, null), OpenRequest.from("BILL", null, null))
    }
}
