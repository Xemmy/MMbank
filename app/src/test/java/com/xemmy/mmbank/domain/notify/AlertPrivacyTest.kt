package com.xemmy.mmbank.domain.notify

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AlertPrivacyTest {
    @Test fun bothOffKeepsAlertsAsBefore() {
        assertFalse(AlertPrivacy.isPrivate(appLockEnabled = false, hideBalances = false))
    }

    @Test fun appLockAloneMakesAlertsPrivate() {
        assertTrue(AlertPrivacy.isPrivate(appLockEnabled = true, hideBalances = false))
    }

    @Test fun hideBalancesAloneMakesAlertsPrivate() {
        assertTrue(AlertPrivacy.isPrivate(appLockEnabled = false, hideBalances = true))
    }

    @Test fun bothOnMakesAlertsPrivate() {
        assertTrue(AlertPrivacy.isPrivate(appLockEnabled = true, hideBalances = true))
    }
}
