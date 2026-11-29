package com.xemmy.mmbank.domain.model

import org.junit.Assert.assertEquals
import org.junit.Test

class BankNamesTest {
    @Test fun smsAppsAreNotNamedAfterTheirCompany() {
        assertEquals("SMS", BankNames.displayName("com.google.android.apps.messaging"))
        assertEquals("SMS", BankNames.displayName("com.samsung.android.messaging"))
    }

    @Test fun bankAppsKeepTheirNames() {
        assertEquals("ADCB", BankNames.displayName("com.adcb.mobile"))
        assertEquals("ADCB", BankNames.displayName("com.adcb.nextgen"))
        assertEquals("ADIB", BankNames.displayName("com.adib.mobile"))
    }

    @Test fun smsSenderIdsAreUnchanged() {
        assertEquals("ADCB", BankNames.displayName("ADCB"))
    }
}
