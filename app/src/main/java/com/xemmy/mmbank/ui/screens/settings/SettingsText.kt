package com.xemmy.mmbank.ui.screens.settings

import com.xemmy.mmbank.domain.ai.AiProviderMode
import com.xemmy.mmbank.ui.util.Say
import com.xemmy.mmbank.ui.util.dates

/**
 * The one name of each Settings page: its row in the menu, its own title bar and its line in the
 * app-wide search all read it, so they can't drift apart.
 */
internal fun SettingsEntry.title(say: Say = Say.English): String = when (this) {
    SettingsEntry.CAPTURE -> say("settings_row_capture", "Capture & permissions")
    SettingsEntry.IMPORT -> say("settings_row_import", "Import & ignore messages")
    SettingsEntry.RULES -> say("settings_row_rules", "Parsing rules")
    SettingsEntry.AI -> say("settings_row_ai", "Local AI parsing")
    SettingsEntry.PREFERENCES -> say("settings_row_preferences", "Currency & preferences")
    SettingsEntry.MONEY_PROFILE -> say("settings_row_money_profile", "Money profile")
    SettingsEntry.NOTIFICATIONS -> say("settings_row_notifications", "Notifications")
    SettingsEntry.CATEGORIES_PEOPLE -> say("settings_row_categories_people", "Categories & people")
    SettingsEntry.LABELS -> say("transaction_editor_labels", "Labels")
    SettingsEntry.MERCHANT_RENAMES -> say("settings_row_renames", "Merchant renames")
    SettingsEntry.APPEARANCE -> say("settings_row_appearance", "Appearance")
    SettingsEntry.SECURITY -> say("settings_row_security", "App lock & PIN")
    SettingsEntry.BACKUP -> say("settings_row_backup", "Backup & restore")
    SettingsEntry.INTEGRITY -> say("integrity_integrity_check", "Integrity check")
    SettingsEntry.DATA_HEALTH -> say("settings_row_data_health", "Data health")
    SettingsEntry.BINANCE -> say("settings_row_binance", "Binance")
    SettingsEntry.DIAGNOSTICS -> say("settings_row_diagnostics", "Diagnostics")
    SettingsEntry.DEMO -> say("demo_demo_mode", "Demo mode")
}

/** Whether bank messages are being read, judged the way Home judges it. */
internal enum class CaptureLine {
    WORKING,
    /** Messages are read, but one of the two ways in, or the battery setting, is missing. */
    SETTING_MISSING,
    STOPPED,
    NO_ACCESS,
}

/**
 * [notificationsStopped] is asked only when notification access is granted: without it nothing was
 * ever going to arrive that way.
 */
internal fun captureLine(
    notificationAccess: Boolean,
    sms: Boolean,
    batteryExempt: Boolean,
    notificationsStopped: () -> Boolean,
): CaptureLine = when {
    !notificationAccess && !sms -> CaptureLine.NO_ACCESS
    notificationAccess && notificationsStopped() -> CaptureLine.STOPPED
    notificationAccess && sms && batteryExempt -> CaptureLine.WORKING
    else -> CaptureLine.SETTING_MISSING
}

/** What the menu needs to know to say how each page is set right now. */
internal data class SettingsMenuState(
    val capture: CaptureLine = CaptureLine.WORKING,
    val crashRecorded: Boolean = false,
    val currency: String = "AED",
    /** Every notification switch, on or off. */
    val alerts: List<Boolean> = emptyList(),
    val binanceConnected: Boolean = false,
    val aiEnabled: Boolean = false,
    val aiMode: AiProviderMode = AiProviderMode.LOCAL,
    val appLockEnabled: Boolean = false,
    val appLockMinutes: Int = 5,
    val demoMode: Boolean = false,
    /** When a backup of any kind was last saved (0 = never). */
    val lastBackupAt: Long = 0L,
    val autoBackupFailed: Boolean = false,
)

/** The line under a page's name in the menu: how it is set, or what it is for. */
internal fun SettingsEntry.about(state: SettingsMenuState, say: Say = Say.English): String = when (this) {
    SettingsEntry.CAPTURE -> when (state.capture) {
        CaptureLine.WORKING -> say("settings_about_capture_ok", "On: your bank messages are being read")
        CaptureLine.SETTING_MISSING -> say("settings_about_capture_partial", "On, but a recommended setting is missing")
        CaptureLine.STOPPED -> say("settings_about_capture_stopped", "Reading seems to have stopped. Tap to fix")
        CaptureLine.NO_ACCESS -> say("settings_about_capture_missing", "Needs a permission. Tap to fix")
    }
    SettingsEntry.IMPORT -> say("settings_about_import", "Paste old messages, or one to stop capturing")
    SettingsEntry.RULES -> say("settings_about_rules", "Teach the app a new bank message format")
    SettingsEntry.AI -> when {
        !state.aiEnabled -> say("settings_about_ai_off", "Off. Can read messages the rules miss")
        state.aiMode == AiProviderMode.ONLINE -> say("settings_about_ai_online", "On, online: message text leaves your phone")
        else -> say("settings_about_ai_local", "On, using a server on this phone")
    }
    SettingsEntry.PREFERENCES ->
        say("settings_about_preferences", "Main currency %1\$s, monthly budget, what Home shows", state.currency)
    SettingsEntry.MONEY_PROFILE -> say("settings_about_money_profile", "Family, visa, income and payday, for better advice")
    SettingsEntry.NOTIFICATIONS -> notificationsSummary(state.alerts, say)
    SettingsEntry.CATEGORIES_PEOPLE -> say("settings_about_categories_people", "Add, rename, merge or delete")
    SettingsEntry.LABELS -> say("settings_about_labels", "Tags you put on transactions")
    SettingsEntry.MERCHANT_RENAMES -> say("settings_about_renames", "Shop names you chose for future messages")
    SettingsEntry.APPEARANCE -> say("settings_about_appearance", "Theme, colours, background and motion")
    SettingsEntry.SECURITY ->
        if (state.appLockEnabled) {
            say("settings_about_security_on", "On, asks again after %1\$s", appLockTimeoutLabel(state.appLockMinutes, say))
        } else {
            say("settings_about_security_off", "Off. Anyone who opens your phone can open MMbank")
        }
    SettingsEntry.BACKUP -> when {
        // The page is about the user's own data, which Demo mode hides.
        state.demoMode -> say("settings_about_backup", "Save an encrypted copy, or restore one")
        state.autoBackupFailed -> say("settings_about_backup_failed", "The automatic backup isn't working. Tap to fix")
        state.lastBackupAt > 0L -> say("settings_about_backup_last", "Last backup: %1\$s", say.dates().date(state.lastBackupAt))
        else -> say("settings_about_backup_none", "No backup yet. Save an encrypted copy")
    }
    SettingsEntry.INTEGRITY -> say("settings_about_integrity", "Compare your accounts with your bank's balances")
    SettingsEntry.DATA_HEALTH -> say("settings_about_data_health", "What is missing or needs checking, in one place")
    SettingsEntry.BINANCE ->
        if (state.binanceConnected) {
            say("settings_about_binance_on", "Connected, read-only")
        } else {
            say("settings_about_binance_off", "Not connected")
        }
    SettingsEntry.DIAGNOSTICS ->
        if (state.crashRecorded) {
            say("settings_about_diagnostics_crash", "The app crashed. Tap to see the report")
        } else {
            say("settings_about_diagnostics_ok", "No problems recorded")
        }
    SettingsEntry.DEMO ->
        if (state.demoMode) {
            say("settings_about_demo_on", "On: your real data is hidden")
        } else {
            say("settings_about_demo_off", "Show made-up data. Yours stays safe")
        }
}

/** "2 of 7 on": how many notification switches are on. */
internal fun notificationsSummary(enabled: List<Boolean>, say: Say = Say.English): String =
    if (enabled.none { it }) {
        say("settings_alerts_all_off", "All off")
    } else {
        say("settings_alerts_count_on", "%1\$s of %2\$s on", enabled.count { it }.toString(), enabled.size.toString())
    }

/** Auto-lock grace-window choices, in minutes: 1/2/5/15 min, then 1/6/12 hours. */
val APP_LOCK_TIMEOUT_OPTIONS_MIN = listOf(1, 2, 5, 15, 60, 360, 720)

/** "15 min" / "6 hr": whole-hour multiples render in hours, else minutes. */
fun appLockTimeoutLabel(minutes: Int, say: Say = Say.English): String =
    if (minutes >= 60 && minutes % 60 == 0) {
        say("settings_hours_short", "%1\$s hr", (minutes / 60).toString())
    } else {
        say("settings_minutes_short", "%1\$s min", minutes.toString())
    }

/** Retention window choices, in months. `0` means "keep everything forever". */
val TRANSACTION_RETENTION_OPTIONS_MONTHS = listOf(0, 6, 12, 24, 36)

/** "Forever" / "6 months" / "1 year" / "3 years": whole-year multiples render in years, else months. */
fun transactionRetentionLabel(months: Int, say: Say = Say.English): String = when {
    months <= 0 -> say("settings_keep_forever", "Forever")
    months == 12 -> say("settings_keep_one_year", "1 year")
    months == 24 -> say("settings_keep_two_years", "2 years")
    months % 12 == 0 -> say("settings_keep_years", "%1\$s years", (months / 12).toString())
    else -> say("settings_keep_months", "%1\$s months", months.toString())
}
