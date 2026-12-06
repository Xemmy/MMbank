package com.xemmy.mmbank.ui.screens.goals

import java.math.BigDecimal
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GoalCelebrationTest {
    private fun d(v: String) = BigDecimal(v)

    @Test
    fun `crossing the target celebrates`() {
        assertTrue(reachesTarget(d("900"), d("250"), d("1000")))
    }

    @Test
    fun `landing exactly on the target celebrates`() {
        assertTrue(reachesTarget(d("750.50"), d("249.50"), d("1000.00")))
    }

    @Test
    fun `falling short does not`() {
        assertFalse(reachesTarget(d("500"), d("499.99"), d("1000")))
    }

    @Test
    fun `a goal already reached never celebrates again`() {
        assertFalse(reachesTarget(d("1000"), d("50"), d("1000")))
        assertFalse(reachesTarget(d("1200"), d("50"), d("1000")))
    }

    @Test
    fun `zero or negative amounts and a missing target never celebrate`() {
        assertFalse(reachesTarget(d("999"), BigDecimal.ZERO, d("1000")))
        assertFalse(reachesTarget(d("999"), d("-5"), d("1000")))
        assertFalse(reachesTarget(BigDecimal.ZERO, d("10"), BigDecimal.ZERO))
    }
}
