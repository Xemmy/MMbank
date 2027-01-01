package com.xemmy.mmbank.ui.designsystem

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** When the + is out of the way and when it is back. Down the page is negative, as Compose reports it. */
class AddButtonRuleTest {

    private val rule = AddButtonRule(slop = 24f)

    private fun down(by: Float) = rule.scrolled(moved = -by, leftOver = 0f)
    private fun up(by: Float) = rule.scrolled(moved = by, leftOver = 0f)

    @Test
    fun `reading on down the page hides it, a small slip doesn't`() {
        assertTrue(down(10f))
        assertTrue(down(10f))
        assertFalse(down(10f))
    }

    @Test
    fun `scrolling back up shows it again`() {
        down(500f)
        assertFalse("a tremble of the finger", up(5f))
        assertTrue(up(20f))
    }

    @Test
    fun `small moves to and fro never add up`() {
        repeat(20) {
            assertTrue(down(15f))
            assertTrue(up(15f))
        }
    }

    @Test
    fun `it is there at either end of the page`() {
        down(500f)
        assertTrue("at the end", rule.scrolled(moved = 0f, leftOver = -8f))
        down(500f)
        assertTrue("the last bit of the way", rule.scrolled(moved = -3f, leftOver = -40f))
        assertTrue("and stays while nothing moves", rule.scrolled(moved = 0f, leftOver = 0f))
    }

    @Test
    fun `a page too short to scroll always has it`() {
        repeat(5) { assertTrue(rule.scrolled(moved = 0f, leftOver = -100f)) }
    }

    @Test
    fun `another page starts with it`() {
        down(500f)
        rule.show()
        assertTrue(rule.shown)
        assertTrue("the old travel is forgotten", down(20f))
    }
}
