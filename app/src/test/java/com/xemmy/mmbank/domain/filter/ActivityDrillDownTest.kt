package com.xemmy.mmbank.domain.filter

import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ActivityDrillDownTest {

    private val oct1 = LocalDate.of(2026, 10, 1)
    private val oct31 = LocalDate.of(2026, 10, 31)

    @Test
    fun `round trip`() {
        val d = ActivityDrillDown(categoryIds = setOf(13, 12), from = oct1, to = oct31, query = "careem")
        assertEquals("cat=12,13;from=2026-10-01;to=2026-10-31;q=careem", d.encode())
        assertEquals(d, ActivityDrillDown.parse(d.encode()))
    }

    @Test
    fun `special characters in the query survive`() {
        val d = ActivityDrillDown(query = "Café & Co; a=b 100%")
        assertEquals(d, ActivityDrillDown.parse(d.encode()))
    }

    @Test
    fun `malformed parts are skipped`() {
        assertNull(ActivityDrillDown.parse("cat=abc;from=nope;junk;=x"))
        assertNull(ActivityDrillDown.parse(""))
        assertNull(ActivityDrillDown.parse(null))
        assertEquals(setOf(5L), ActivityDrillDown.parse("cat=5,x;from=bad")!!.categoryIds)
    }

    @Test
    fun `reversed dates are swapped`() {
        val d = ActivityDrillDown.parse("from=2026-10-31;to=2026-10-01")!!
        assertEquals(oct1, d.from)
        assertEquals(oct31, d.to)
    }

    @Test
    fun `applies to fresh filters`() {
        val f = ActivityDrillDown(categoryIds = setOf(2), from = oct1, to = oct31, query = "zuma").applyTo()
        assertEquals(DateRangeFilter.Custom(oct1, oct31), f.dateRange)
        assertEquals("zuma", f.query)
        assertEquals(setOf(2L), f.categoryIds)
    }

    @Test
    fun `missing parts keep the base filters`() {
        val base = ActivityFilters(dateRange = DateRangeFilter.Past7Days, query = "x")
        val f = ActivityDrillDown(categoryIds = setOf(2)).applyTo(base)
        assertEquals(DateRangeFilter.Past7Days, f.dateRange)
        assertEquals("x", f.query)
        assertEquals(setOf(2L), f.categoryIds)
    }

    @Test
    fun categoryDrillWithWindowRoundTrips() {
        val drill = ActivityDrillDown(setOf(2L, 1L), java.time.LocalDate.of(2026, 3, 1), java.time.LocalDate.of(2026, 3, 31))
        assertEquals(drill, ActivityDrillDown.parse(drill.encode()))
    }

    @Test
    fun `the no-category id survives encoding and reaches the filters`() {
        val none = ActivityFilters.NO_CATEGORY_ID
        val d = ActivityDrillDown(categoryIds = setOf(9, none), from = oct1, to = oct31)
        assertEquals("cat=-1,9;from=2026-10-01;to=2026-10-31", d.encode())
        assertEquals(d, ActivityDrillDown.parse(d.encode()))
        assertEquals(setOf(9L, none), ActivityDrillDown.parse(d.encode())!!.applyTo().categoryIds)
        // On its own it is a real filter, not an empty (no-op) drill-down.
        val alone = ActivityDrillDown(categoryIds = setOf(none))
        assertFalse(alone.isEmpty)
        assertEquals(setOf(none), ActivityDrillDown.parse(alone.encode())!!.applyTo().categoryIds)
    }

    @Test
    fun `a route argument is applied once per screen visit, not again on coming back`() {
        // First arrival: nothing applied yet.
        assertTrue(ActivityDrillDown.shouldApply("unassigned", lastApplied = null))
        // Back from the editor with the same argument: the user may have cleared it since.
        assertFalse(ActivityDrillDown.shouldApply("unassigned", lastApplied = "unassigned"))
        // A different argument, and no argument at all.
        assertTrue(ActivityDrillDown.shouldApply("c=5", lastApplied = "c=4"))
        assertFalse(ActivityDrillDown.shouldApply("", lastApplied = null))
    }
}
