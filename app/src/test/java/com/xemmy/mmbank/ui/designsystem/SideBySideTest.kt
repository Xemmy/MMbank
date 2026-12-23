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
}
