package com.xemmy.mmbank.ui.util

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TopPinnedListTest {

    private val loading = listOf<Any?>(false, false, false)
    private val setupArrived = listOf<Any?>(true, true, false)

    @Test fun `a card arriving above the first one keeps the list at the top`() {
        assertTrue(keepAtTop(loading, setupArrived, firstIndex = 0, firstOffset = 0))
    }

    @Test fun `a card leaving keeps the list at the top too`() {
        assertTrue(keepAtTop(setupArrived, loading, firstIndex = 0, firstOffset = 0))
    }

    @Test fun `nothing moves once the user has scrolled`() {
        assertFalse(keepAtTop(loading, setupArrived, firstIndex = 0, firstOffset = 1))
        assertFalse(keepAtTop(loading, setupArrived, firstIndex = 3, firstOffset = 0))
    }

    @Test fun `the first show and an unchanged set do nothing`() {
        assertFalse(keepAtTop(null, loading, firstIndex = 0, firstOffset = 0))
        assertFalse(keepAtTop(loading, loading.toList(), firstIndex = 0, firstOffset = 0))
    }
}
