package com.xemmy.mmbank.ui.screens.settings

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
}
