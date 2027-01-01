package com.xemmy.mmbank.ui.screens.settings

import com.xemmy.mmbank.domain.ai.AiProviderMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SettingsGroupsTest {
    @Test
    fun everyEntryAppearsInExactlyOneGroup() {
        val placed = SettingsGroup.entries.flatMap { it.entries }
        assertEquals(SettingsEntry.entries.toSet(), placed.toSet())
        assertEquals(placed.size, placed.toSet().size)
    }

    @Test
    fun routesAreUnique() {
        val routes = SettingsEntry.entries.map { it.route }
        assertEquals(routes.size, routes.toSet().size)
    }

    @Test
    fun noEmptyGroups() {
        assertTrue(SettingsGroup.entries.all { it.entries.isNotEmpty() })
    }

    @Test
    fun groupOrderMatchesPlan() {
        assertEquals(
            listOf("Capture", "Money", "App", "Data & connections", "About"),
            SettingsGroup.entries.map { it.title },
        )
    }

    @Test
    fun noGroupHoldsASingleRow() {
        SettingsGroup.entries.forEach { assertTrue(it.title, it.entries.size >= 2) }
    }

    @Test
    fun appGroupHoldsNotificationsAppearanceAndSecurity() {
        assertEquals("settings_notifications", SettingsEntry.NOTIFICATIONS.route)
        assertEquals(
            listOf(SettingsEntry.NOTIFICATIONS, SettingsEntry.APPEARANCE, SettingsEntry.SECURITY),
            SettingsGroup.APP.entries,
        )
        assertEquals(SettingsEntry.BINANCE, SettingsGroup.DATA.entries.last())
    }

    @Test
    fun notificationsSummaryCountsTheSwitchesThatAreOn() {
        assertEquals("All off", notificationsSummary(listOf(false, false, false, false)))
        assertEquals("1 of 4 on", notificationsSummary(listOf(true, false, false, false)))
        assertEquals("4 of 4 on", notificationsSummary(listOf(true, true, true, true)))
        assertEquals("All off", notificationsSummary(emptyList()))
    }

    @Test
    fun everyPageHasItsOwnNameAndSaysHowItIsSet() {
        val titles = SettingsEntry.entries.map { it.title() }
        assertTrue(titles.none { it.isBlank() })
        assertEquals(titles.size, titles.toSet().size)
        SettingsEntry.entries.forEach { assertTrue(it.name, it.about(SettingsMenuState()).isNotBlank()) }
    }

    @Test
    fun theMenuSaysWhatNeedsAttention() {
        val calm = SettingsMenuState()
        val off = SettingsMenuState(
            capture = CaptureLine.NO_ACCESS, crashRecorded = true, demoMode = true, appLockEnabled = true, appLockMinutes = 60,
        )
        assertEquals("Needs a permission. Tap to fix", SettingsEntry.CAPTURE.about(off))
        assertEquals("On: your bank messages are being read", SettingsEntry.CAPTURE.about(calm))
        assertEquals("The app crashed. Tap to see the report", SettingsEntry.DIAGNOSTICS.about(off))
        assertEquals("On, asks again after 1 hr", SettingsEntry.SECURITY.about(off))
        assertEquals("On: your real data is hidden", SettingsEntry.DEMO.about(off))
    }

    @Test
    fun theCaptureLineSaysWhatHomeSays() {
        fun line(notifications: Boolean, sms: Boolean, battery: Boolean, stopped: Boolean = false) =
            captureLine(notifications, sms, battery) { stopped }
        assertEquals(CaptureLine.WORKING, line(true, true, true))
        // Only a recommended setting is missing: messages are still read.
        assertEquals(CaptureLine.SETTING_MISSING, line(true, true, false))
        assertEquals(CaptureLine.SETTING_MISSING, line(true, false, true))
        assertEquals(CaptureLine.SETTING_MISSING, line(false, true, true))
        assertEquals(CaptureLine.NO_ACCESS, line(false, false, true))
        assertEquals(CaptureLine.STOPPED, line(true, true, true, stopped = true))
        // Without notification access, silence from that side means nothing.
        assertEquals(CaptureLine.SETTING_MISSING, line(false, true, true, stopped = true))

        fun words(capture: CaptureLine) = SettingsEntry.CAPTURE.about(SettingsMenuState(capture = capture))
        assertEquals("On, but a recommended setting is missing", words(CaptureLine.SETTING_MISSING))
        assertEquals("Reading seems to have stopped. Tap to fix", words(CaptureLine.STOPPED))
    }

    @Test
    fun theBackupLineSaysWhetherThereIsACopy() {
        val at = java.time.LocalDate.of(2026, 12, 3).atTime(12, 0).atZone(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli()
        val saved = SettingsMenuState(lastBackupAt = at)
        assertEquals("No backup yet. Save an encrypted copy", SettingsEntry.BACKUP.about(SettingsMenuState()))
        assertEquals("Last backup: 3 Dec 2026", SettingsEntry.BACKUP.about(saved))
        assertEquals("The automatic backup isn't working. Tap to fix", SettingsEntry.BACKUP.about(saved.copy(autoBackupFailed = true)))
        assertEquals(
            "Save an encrypted copy, or restore one",
            SettingsEntry.BACKUP.about(saved.copy(autoBackupFailed = true, demoMode = true)),
        )
    }

    @Test
    fun onlineAiIsNeverDescribedAsLocal() {
        fun line(on: Boolean, mode: AiProviderMode) = SettingsEntry.AI.about(SettingsMenuState(aiEnabled = on, aiMode = mode))
        assertEquals("On, online: message text leaves your phone", line(true, AiProviderMode.ONLINE))
        assertEquals("On, using a server on this phone", line(true, AiProviderMode.LOCAL))
        assertEquals(line(false, AiProviderMode.LOCAL), line(false, AiProviderMode.ONLINE))
    }

    @Test
    fun keepingPaymentsIsWordedInMonthsAndYears() {
        assertEquals(
            listOf("Forever", "6 months", "1 year", "2 years", "3 years"),
            TRANSACTION_RETENTION_OPTIONS_MONTHS.map { transactionRetentionLabel(it) },
        )
    }
}
