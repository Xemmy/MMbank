package com.xemmy.mmbank.ui.theme

import com.xemmy.mmbank.domain.model.MotionLevel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MotionSpecTest {

    @Test
    fun `each level maps to its own spec`() {
        MotionLevel.entries.forEach { assertEquals(it, MotionSpec.of(it).level) }
    }

    @Test
    fun `Off draws everything in its final state`() {
        val s = MotionSpec.OFF
        assertNull(s.countUpMillis)
        assertNull(s.chartRevealMillis)
        assertNull(s.progressMillis)
        assertNull(s.listEnterMillis)
        assertEquals(0, s.chartStaggerMillis)
        assertEquals(0, s.listStaggerMillis)
        assertEquals(0, s.listSlideDp)
        assertEquals(1f, s.pressScale, 0f)
        assertFalse(s.itemPlacement || s.springs || s.tabPop || s.confetti || s.navTransitions || s.ambient)
    }

    @Test
    fun `Subtle keeps fades, reveals and transitions but nothing playful`() {
        val s = MotionSpec.SUBTLE
        assertNotNull(s.chartRevealMillis)
        assertNotNull(s.progressMillis)
        assertNotNull(s.listEnterMillis)
        assertTrue(s.itemPlacement && s.navTransitions && s.ambient)
        assertNull(s.countUpMillis)
        assertEquals(0, s.chartStaggerMillis)
        assertEquals(0, s.listStaggerMillis)
        assertEquals(0, s.listSlideDp)
        assertEquals(1f, s.pressScale, 0f)
        assertFalse(s.springs || s.tabPop || s.confetti)
    }

    @Test
    fun `Full turns every effect on`() {
        val s = MotionSpec.FULL
        assertNotNull(s.countUpMillis)
        assertNotNull(s.chartRevealMillis)
        assertNotNull(s.progressMillis)
        assertNotNull(s.listEnterMillis)
        assertTrue(s.chartStaggerMillis > 0 && s.listStaggerMillis > 0 && s.listSlideDp > 0)
        assertTrue(s.pressScale < 1f && s.pressScale > 0.9f)
        assertTrue(s.itemPlacement && s.springs && s.tabPop && s.confetti && s.navTransitions && s.ambient)
    }

    @Test
    fun `Full lasts at least as long as Subtle and nothing runs over a second`() {
        val full = MotionSpec.FULL
        val subtle = MotionSpec.SUBTLE
        assertTrue(full.chartRevealMillis!! >= subtle.chartRevealMillis!!)
        assertTrue(full.progressMillis!! >= subtle.progressMillis!!)
        assertTrue(full.listEnterMillis!! >= subtle.listEnterMillis!!)
        for (s in listOf(full, subtle)) {
            listOfNotNull(s.countUpMillis, s.chartRevealMillis, s.progressMillis, s.listEnterMillis)
                .forEach { assertTrue("$it ms", it in 1..1000) }
        }
    }

    @Test
    fun `motion tokens are ordered short to long`() {
        assertTrue(MMMotion.SHORT < MMMotion.MEDIUM && MMMotion.MEDIUM < MMMotion.LONG)
    }
}
