package com.xemmy.mmbank.ui.designsystem

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SideBySideTest {

    /** A pair of fields, or a name and its amount, go under each other where half the width would cut them. */
    @Test
    fun `two things share a line until the text is too large for the screen`() {
        assertTrue(fitsSideBySide(widthDp = 411, fontScale = 1f))
        assertTrue(fitsSideBySide(widthDp = 360, fontScale = 1f))
        assertFalse(fitsSideBySide(widthDp = 360, fontScale = 1.3f))
        assertFalse(fitsSideBySide(widthDp = 320, fontScale = 1f))
    }

    @Test
    fun `an amount goes under a name it would squeeze`() {
        // A short amount never pushes the name away, however long the name is.
        assertTrue(sharesLine(width = 300, amountWidth = 120, gap = 8) { 900 })
        // A wide amount stays beside a name that fits next to it...
        assertTrue(sharesLine(width = 300, amountWidth = 200, gap = 8) { 92 })
        // ...and goes under one that doesn't.
        assertFalse(sharesLine(width = 300, amountWidth = 200, gap = 8) { 93 })
    }
}
