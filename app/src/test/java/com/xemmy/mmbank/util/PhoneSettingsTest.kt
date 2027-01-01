package com.xemmy.mmbank.util

import android.provider.Settings
import com.xemmy.mmbank.util.PhoneSettings.About
import com.xemmy.mmbank.util.PhoneSettings.Goal
import com.xemmy.mmbank.util.PhoneSettings.Page
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PhoneSettingsTest {

    @Test
    fun `notification access opens MMbank's own switch, or the list on an older phone`() {
        assertEquals(
            Page(Settings.ACTION_NOTIFICATION_LISTENER_DETAIL_SETTINGS, About.LISTENER),
            PhoneSettings.pages(Goal.NOTIFICATION_ACCESS, 30).first(),
        )
        assertEquals(Page(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS), PhoneSettings.pages(Goal.NOTIFICATION_ACCESS, 29).first())
    }

    @Test
    fun `every way in ends at the phone's plain settings`() {
        for (goal in Goal.entries) for (sdk in listOf(26, 30, 35)) {
            val pages = PhoneSettings.pages(goal, sdk)
            assertEquals("$goal on $sdk", Page(Settings.ACTION_SETTINGS), pages.last())
            assertEquals("$goal on $sdk", pages.size, pages.distinct().size)
        }
    }

    @Test
    fun `a page the phone doesn't have is passed over`() {
        val pages = PhoneSettings.pages(Goal.NOTIFICATION_ACCESS, 35)
        val tried = mutableListOf<Page>()
        val opened = PhoneSettings.openFirst(pages) {
            tried += it
            tried.size == pages.size
        }
        assertEquals(pages, tried)
        assertEquals(Page(Settings.ACTION_SETTINGS), opened)
    }

    @Test
    fun `the first page that opens is the only one opened`() {
        val pages = PhoneSettings.pages(Goal.THIS_APP, 35)
        val tried = mutableListOf<Page>()
        assertEquals(pages.first(), PhoneSettings.openFirst(pages) { tried.add(it) })
        assertEquals(pages.take(1), tried)
    }

    @Test
    fun `no page opens`() {
        assertNull(PhoneSettings.openFirst(PhoneSettings.pages(Goal.BATTERY, 35)) { false })
    }
}
