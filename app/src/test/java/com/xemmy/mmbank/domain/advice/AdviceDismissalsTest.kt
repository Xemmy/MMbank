package com.xemmy.mmbank.domain.advice

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AdviceDismissalsTest {

    private val day = 24L * 60 * 60 * 1000

    @Test
    fun `a snooze hides a card until it runs out`() {
        val map = AdviceDismissals.snooze(emptyMap(), "savings_rate", nowMillis = 1_000L)
        val until = 1_000L + 30 * day
        assertEquals(until, map["savings_rate"])
        assertTrue(AdviceDismissals.isHidden(map, "savings_rate", 1_001L))
        assertTrue(AdviceDismissals.isHidden(map, "savings_rate", until - 1))
        assertFalse(AdviceDismissals.isHidden(map, "savings_rate", until))
        assertFalse(AdviceDismissals.isHidden(map, "other", 1_001L))
    }

    @Test
    fun `not for me hides a card for good`() {
        val map = AdviceDismissals.dismiss(emptyMap(), "debt_burden")
        assertEquals(AdviceDismissals.FOREVER, map["debt_burden"])
        assertTrue(AdviceDismissals.isHidden(map, "debt_burden", Long.MAX_VALUE))
    }

    @Test
    fun `pruning drops finished snoozes but keeps dismissals`() {
        val map = mapOf("old" to 500L, "live" to 5_000L, "forever" to 0L)
        assertEquals(mapOf("live" to 5_000L, "forever" to 0L), AdviceDismissals.prune(map, 1_000L))
    }

    @Test
    fun `the map survives encode and decode`() {
        val map = mapOf("card_due:Mashreq Cashback" to 123L, "savings_rate" to 0L)
        assertEquals(map, AdviceDismissals.decode(AdviceDismissals.encode(map)))
    }

    @Test
    fun `decoding skips unreadable lines and never throws`() {
        assertEquals(emptyMap<String, Long>(), AdviceDismissals.decode(null))
        assertEquals(emptyMap<String, Long>(), AdviceDismissals.decode(""))
        assertEquals(mapOf("a" to 5L, "b" to 0L), AdviceDismissals.decode("a=5\nb=0\nbad\nc=x\nd=-1\n=7"))
    }

    @Test
    fun `a name cannot break the storage format`() {
        assertEquals("card_due:A B C", AdviceDismissals.cleanKey("card_due:A=B\nC"))
        val key = AdviceDismissals.cleanKey("creep:Coffee = lattes")
        assertEquals(mapOf(key to 9L), AdviceDismissals.decode(AdviceDismissals.encode(mapOf(key to 9L))))
    }
}
