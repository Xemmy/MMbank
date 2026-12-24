package com.xemmy.mmbank.ui.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Which row is the one the user just added, and how far the list goes to show it. */
class NewRowTest {

    @Test
    fun `only what appeared while the user was adding is new`() {
        assertEquals(listOf(3L), addedRows(listOf(1, 2), listOf(1, 3, 2), adding = true))
        assertEquals("a payment captured meanwhile", emptyList<Long>(), addedRows(listOf(1, 2), listOf(1, 3, 2), adding = false))
        assertEquals("the first look at the list", emptyList<Long>(), addedRows(null, listOf(1, 2), adding = true))
        assertEquals("the very first row", listOf(1L), addedRows(emptyList(), listOf(1), adding = true))
        assertEquals("a removed row", emptyList<Long>(), addedRows(listOf(1, 2), listOf(1), adding = true))
        assertEquals("another order", emptyList<Long>(), addedRows(listOf(1, 2), listOf(2, 1), adding = true))
    }

    @Test
    fun `the list moves only as far as it must`() {
        assertEquals("in view", 0, rowOffset(offset = 100, size = 80, end = 600))
        assertEquals("cut off at the top", -30, rowOffset(offset = -30, size = 80, end = 600))
        assertEquals("under the add button's space", 40, rowOffset(offset = 560, size = 80, end = 600))
        assertEquals("touching the end", 0, rowOffset(offset = 520, size = 80, end = 600))
        assertEquals("taller than the page: its top is shown", 200, rowOffset(offset = 200, size = 900, end = 600))
    }

    @Test
    fun `the search starts towards the row`() {
        assertTrue(liesAbove(2, visible = listOf(5, 6, 7)))
        assertFalse(liesAbove(9, visible = listOf(5, 6, 7)))
        assertFalse("only other cards on screen", liesAbove(2, visible = emptyList()))
        assertFalse("not in the list", liesAbove(null, visible = listOf(5)))
    }
}
