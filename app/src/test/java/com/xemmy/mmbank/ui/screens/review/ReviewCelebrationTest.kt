package com.xemmy.mmbank.ui.screens.review

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ReviewCelebrationTest {

    /** Replays queue sizes the way the screen sees them and counts celebrations. */
    private fun celebrations(sizes: List<Int>): Int {
        var peak = 0
        var celebrated = false
        var count = 0
        for (size in sizes) {
            if (size > peak) peak = size
            if (clearedNow(peak, size, celebrated)) {
                celebrated = true
                count++
            }
        }
        return count
    }

    @Test
    fun `opening an already empty queue never celebrates`() {
        assertEquals(0, celebrations(listOf(0, 0)))
    }

    @Test
    fun `working a queue down to zero celebrates once`() {
        assertEquals(1, celebrations(listOf(0, 3, 2, 1, 0)))
    }

    @Test
    fun `refilling and clearing again in one visit does not celebrate twice`() {
        assertEquals(1, celebrations(listOf(0, 2, 0, 4, 0)))
    }

    @Test
    fun `a queue still holding items is not cleared`() {
        assertFalse(clearedNow(peakThisVisit = 5, current = 1, alreadyCelebrated = false))
        assertTrue(clearedNow(peakThisVisit = 5, current = 0, alreadyCelebrated = false))
    }
}
