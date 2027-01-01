package com.xemmy.mmbank.domain.ai

/** Pure rule for when the app must say that AI parsing sends message text away. */
object AiPrivacyStatus {
    /** True only when AI parsing is on AND pointed at an online provider. */
    fun sendsTextOffDevice(enabled: Boolean, mode: AiProviderMode): Boolean =
        enabled && mode == AiProviderMode.ONLINE
}
