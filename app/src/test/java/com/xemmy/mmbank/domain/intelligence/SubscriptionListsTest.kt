package com.xemmy.mmbank.domain.intelligence

import com.xemmy.mmbank.domain.model.Subscription
import com.xemmy.mmbank.domain.model.SubscriptionCadence
import java.math.BigDecimal
import org.junit.Assert.assertEquals
import org.junit.Test

class SubscriptionListsTest {

    private fun row(id: Long, name: String, due: Long = 0, confidence: Double = 1.0, dismissed: Boolean = false, ended: Long? = null) = Subscription(
        id = id, merchant = name, averageAmount = BigDecimal("30"), currencyCode = "AED", cadence = SubscriptionCadence.MONTHLY,
        nextDueDateMillis = due, lastSeenMillis = 0, occurrenceCount = 3, confidence = confidence, dismissed = dismissed, endedAtMillis = ended,
    )

    private val rows = listOf(
        row(1, "Netflix", due = 20),
        row(2, "Spotify", due = 10, confidence = 0.8),
        row(3, "notion", confidence = 0.5),
        row(4, "Medium", confidence = 0.5),
        row(5, "Figma", confidence = 0.7),
        row(6, "Shahid", ended = 100),
        row(7, "OSN", ended = 200),
        row(8, "zoom", dismissed = true),
        row(9, "Adobe", dismissed = true, confidence = 0.4),
        // Removing a row clears its end date, but an old backup can hold both.
        row(10, "Hulu", dismissed = true, ended = 50),
    )

    private fun names(rows: List<Subscription>) = rows.map { it.merchant }

    @Test
    fun `each list has its rows in its own order`() {
        val lists = SubscriptionLists.of(rows)
        assertEquals(listOf("Spotify", "Netflix"), names(lists.active))
        assertEquals(listOf("Figma", "Medium", "notion"), names(lists.possible))
        assertEquals(listOf("OSN", "Shahid"), names(lists.ended))
        assertEquals(listOf("Adobe", "Hulu", "zoom"), names(lists.removed))
    }

    @Test
    fun `a row is in exactly one list, whatever its state`() {
        val lists = SubscriptionLists.of(rows)
        val shown = (lists.active + lists.possible + lists.ended + lists.removed).map { it.id }
        assertEquals("the page keys its rows by id: one twice closes the app", rows.map { it.id }, shown.sorted())
    }
}
