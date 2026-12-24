package com.xemmy.mmbank.ui.navigation

import com.xemmy.mmbank.domain.notify.AlertKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class AlertRoutesTest {

    @Test fun eachAlertOpensItsScreen() {
        assertEquals(Routes.BILLS, AlertRoutes.routeFor(AlertKind.BILL))
        assertEquals(Routes.BUDGETS, AlertRoutes.routeFor(AlertKind.DAILY_BUDGET))
        assertEquals(Routes.BUDGETS, AlertRoutes.routeFor(AlertKind.CATEGORY_CAP))
        assertEquals(Routes.ADVICE, AlertRoutes.routeFor(AlertKind.PAYDAY))
        assertEquals(Routes.REVIEW_TRANSACTIONS, AlertRoutes.routeFor(AlertKind.NEW_PAYMENT))
    }

    @Test fun aPaymentReminderOpensThePaymentItIsAbout() {
        assertEquals(Routes.accountHistory(3L), AlertRoutes.routeFor(AlertKind.CARD_DUE, 3L))
        assertEquals(Routes.accountHistory(4L), AlertRoutes.routeFor(AlertKind.LOAN_DUE, 4L))
        assertEquals(Routes.payLaterDetail(5L), AlertRoutes.routeFor(AlertKind.PAY_LATER_DUE, 5L))
        assertEquals(Routes.subscriptionDetail(6L), AlertRoutes.routeFor(AlertKind.SUBSCRIPTION, 6L))
        // Which one isn't known: the list it is in.
        assertEquals(Routes.UPCOMING, AlertRoutes.routeFor(AlertKind.CARD_DUE))
        assertEquals(Routes.UPCOMING, AlertRoutes.routeFor(AlertKind.LOAN_DUE, 0L))
        assertEquals(Routes.UPCOMING, AlertRoutes.routeFor(AlertKind.PAY_LATER_DUE, -1L))
        assertEquals(Routes.SUBSCRIPTIONS, AlertRoutes.routeFor(AlertKind.SUBSCRIPTION))
    }

    @Test fun dayAndWeekAlertsStayOnHome() {
        assertNull(AlertRoutes.routeFor(AlertKind.WEEKLY_DIGEST))
        assertNull(AlertRoutes.routeFor(AlertKind.SPEND_DAY))
    }

    @Test fun unusualChargeOpensTheChargeWhenItsIdIsKnown() {
        assertEquals("transaction_editor?id=42", AlertRoutes.routeFor(AlertKind.UNUSUAL_CHARGE, 42L))
        assertNull(AlertRoutes.routeFor(AlertKind.UNUSUAL_CHARGE, null))
        assertNull(AlertRoutes.routeFor(AlertKind.UNUSUAL_CHARGE, 0L))
        assertNull(AlertRoutes.routeFor(AlertKind.UNUSUAL_CHARGE, -1L))
    }

    @Test fun everyRouteIsOwnedByATabAndIsNotATabRoot() {
        for (kind in AlertKind.entries) {
            val route = AlertRoutes.routeFor(kind, 7L) ?: continue
            assertNotNull("$kind opens $route, which no tab owns", TabRouting.tabFor(route))
            assertFalse("$kind jumps straight to the tab root $route", NavTransitions.isTabRoot(route))
        }
    }

    @Test fun extrasMapOnlyKnownKinds() {
        assertEquals(Routes.BILLS, AlertRoutes.routeFor("BILL", null))
        assertEquals("transaction_editor?id=5", AlertRoutes.routeFor("UNUSUAL_CHARGE", 5L))
        assertNull(AlertRoutes.routeFor(null, null))
        assertNull(AlertRoutes.routeFor("", null))
        assertNull(AlertRoutes.routeFor("bill", null))
        assertNull(AlertRoutes.routeFor("settings", null))
        assertNull(AlertRoutes.routeFor(Routes.SETTINGS_CAPTURE, 3L))
    }

    @Test fun kindNamesRoundTrip() {
        for (kind in AlertKind.entries) assertEquals(kind, AlertKind.fromName(kind.name))
    }
}
