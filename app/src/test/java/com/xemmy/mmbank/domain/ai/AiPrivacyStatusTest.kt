package com.xemmy.mmbank.domain.ai

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AiPrivacyStatusTest {
    @Test fun onlyEnabledOnlineSendsTextOffDevice() {
        assertTrue(AiPrivacyStatus.sendsTextOffDevice(true, AiProviderMode.ONLINE))
        assertFalse(AiPrivacyStatus.sendsTextOffDevice(true, AiProviderMode.LOCAL))
        assertFalse(AiPrivacyStatus.sendsTextOffDevice(false, AiProviderMode.ONLINE))
        assertFalse(AiPrivacyStatus.sendsTextOffDevice(false, AiProviderMode.LOCAL))
    }
}
