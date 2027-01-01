package com.xemmy.mmbank.ui.motion

import com.xemmy.mmbank.ui.designsystem.ArcSpec
import com.xemmy.mmbank.ui.designsystem.ChartPoint
import com.xemmy.mmbank.ui.designsystem.donutArcs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MotionMathTest {

    // -- animationStart ---------------------------------------------------------

    @Test
    fun `disabled count-up always snaps`() {
        assertNull(animationStart(null, 500.0, enabled = false))
        assertNull(animationStart(100.0, 500.0, enabled = false))
    }

    @Test
    fun `the first value counts up from zero`() {
        assertEquals(0.0, animationStart(null, 46_122.5, enabled = true)!!, 0.0)
        assertEquals(0.0, animationStart(null, -300.0, enabled = true)!!, 0.0)
    }

    @Test
    fun `a first value of about zero snaps`() {
        assertNull(animationStart(null, 0.0, enabled = true))
        assertNull(animationStart(null, 0.004, enabled = true))
    }

    @Test
    fun `cold start shows zero then counts from it to the real figure`() {
        // The dashboard's first state has net worth 0.0, the real figure arrives next.
        assertNull(animationStart(null, 0.0, enabled = true))
        assertEquals(0.0, animationStart(0.0, 12_000.0, enabled = true)!!, 0.0)
    }

    @Test
    fun `a later change counts from the value on screen`() {
        assertEquals(800.0, animationStart(800.0, 1_250.0, enabled = true)!!, 0.0)
    }

    @Test
    fun `a change under half a cent snaps`() {
        assertNull(animationStart(100.0, 100.004, enabled = true))
        assertNull(animationStart(100.0, 100.0, enabled = true))
    }

    @Test
    fun `non-finite values snap`() {
        assertNull(animationStart(null, Double.NaN, enabled = true))
        assertNull(animationStart(Double.POSITIVE_INFINITY, 5.0, enabled = true))
    }

    // -- countUpValue -----------------------------------------------------------

    @Test
    fun `count-up endpoints are exact`() {
        assertEquals(10.0, countUpValue(10.0, 90.0, 0f), 0.0)
        assertEquals(90.0, countUpValue(10.0, 90.0, 1f), 0.0)
        assertEquals(90.0, countUpValue(10.0, 90.0, 1.5f), 0.0)
        assertEquals(10.0, countUpValue(10.0, 90.0, -0.5f), 0.0)
    }

    @Test
    fun `a large balance lands exactly on its cents`() {
        assertEquals(12_345_678.91, countUpValue(0.0, 12_345_678.91, 1f), 0.0)
    }

    @Test
    fun `in-between values are rounded to the currency's digits`() {
        assertEquals(50.0, countUpValue(0.0, 100.0, 0.5f), 0.0)
        val v = countUpValue(0.0, 1_000.0, 0.333f, fractionDigits = 2)
        assertEquals(333.0, v, 0.0)
        val whole = countUpValue(0.0, 1_001.0, 0.5f, fractionDigits = 0)
        assertEquals(501.0, whole, 0.0)
        val three = countUpValue(0.0, 1.0, 0.1234f, fractionDigits = 3)
        assertEquals(0.123, three, 1e-12)
    }

    @Test
    fun `counting across zero passes through it`() {
        assertEquals(0.0, countUpValue(-100.0, 100.0, 0.5f), 0.0)
        assertTrue(countUpValue(-100.0, 100.0, 0.25f) < 0.0)
        assertTrue(countUpValue(-100.0, 100.0, 0.75f) > 0.0)
    }

    // -- revealStart --------------------------------------------------------------

    @Test
    fun `a chart reveals from zero only for new data while enabled`() {
        assertEquals(0f, revealStart(null, 7, enabled = true), 0f)
        assertEquals(0f, revealStart(3, 7, enabled = true), 0f)
        assertEquals(1f, revealStart(7, 7, enabled = true), 0f)
        assertEquals(1f, revealStart(null, 7, enabled = false), 0f)
    }

    // -- revealedArcs -------------------------------------------------------------

    @Test
    fun `no progress hides every arc and full progress is the identity`() {
        val arcs = donutArcs(listOf(40.0, 35.0, 25.0))
        assertTrue(revealedArcs(arcs, 0f).all { it.sweep == 0f })
        assertEquals(arcs, revealedArcs(arcs, 1f))
    }

    @Test
    fun `half way through two equal slices shows exactly the first`() {
        val arcs = donutArcs(listOf(50.0, 50.0))
        val half = revealedArcs(arcs, 0.5f)
        assertEquals(arcs[0].sweep, half[0].sweep, 0.001f)
        assertEquals(0f, half[1].sweep, 0f)
        assertEquals(arcs.map { it.startAngle }, half.map { it.startAngle })
    }

    @Test
    fun `revealed sweeps only grow and never exceed the real arc`() {
        val arcs = donutArcs(listOf(10.0, 60.0, 20.0, 10.0))
        var previous = revealedArcs(arcs, 0f)
        for (step in 1..20) {
            val now = revealedArcs(arcs, step / 20f)
            now.forEachIndexed { i, arc ->
                assertTrue(arc.sweep >= previous[i].sweep)
                assertTrue(arc.sweep <= arcs[i].sweep)
            }
            previous = now
        }
    }

    @Test
    fun `a single full ring is revealed proportionally`() {
        val arcs = listOf(ArcSpec(-90f, 360f))
        assertEquals(90f, revealedArcs(arcs, 0.25f)[0].sweep, 0.001f)
    }

    // -- staggeredFraction / staggerWindow ----------------------------------------

    @Test
    fun `with a full window every bar grows together`() {
        for (i in 0 until 5) assertEquals(0.4f, staggeredFraction(i, 5, 0.4f, 1f), 0.0001f)
    }

    @Test
    fun `the first bar leads and the last finishes exactly at the end`() {
        val n = 6
        val w = 0.5f
        val mid = (0 until n).map { staggeredFraction(it, n, 0.5f, w) }
        assertTrue(mid.zipWithNext().all { (a, b) -> a >= b })
        assertTrue(mid.first() > mid.last())
        assertEquals(1f, staggeredFraction(n - 1, n, 1f, w), 0f)
        assertTrue(staggeredFraction(n - 1, n, 0.99f, w) < 1f)
        assertEquals(1f, staggeredFraction(0, n, w, w), 0.0001f)
    }

    @Test
    fun `bars are empty at the start and full at the end`() {
        for (i in 0 until 4) {
            assertEquals(0f, staggeredFraction(i, 4, 0f, 0.4f), 0f)
            assertEquals(1f, staggeredFraction(i, 4, 1f, 0.4f), 0f)
        }
    }

    @Test
    fun `stagger window shrinks with more bars but never below 0_3`() {
        assertEquals(1f, staggerWindow(1, 40, 700), 0f)
        assertEquals(1f, staggerWindow(6, 0, 700), 0f)
        assertEquals(1f, staggerWindow(6, 40, 0), 0f)
        assertEquals(1f - 200f / 700f, staggerWindow(6, 40, 700), 0.0001f)
        assertEquals(0.3f, staggerWindow(40, 40, 700), 0f)
    }

    // -- partialPolyline ----------------------------------------------------------

    private val line = listOf(ChartPoint(0f, 10f), ChartPoint(10f, 0f), ChartPoint(20f, 20f))

    @Test
    fun `a line starts as its first point and ends complete`() {
        assertEquals(listOf(line[0]), partialPolyline(line, 0f))
        assertEquals(line, partialPolyline(line, 1f))
    }

    @Test
    fun `the tip is interpolated between two points`() {
        val quarter = partialPolyline(line, 0.25f)
        assertEquals(2, quarter.size)
        assertEquals(ChartPoint(5f, 5f), quarter[1])
        val threeQuarters = partialPolyline(line, 0.75f)
        assertEquals(3, threeQuarters.size)
        assertEquals(ChartPoint(15f, 10f), threeQuarters[2])
    }

    @Test
    fun `a cut exactly on a point adds no duplicate tip`() {
        assertEquals(line.take(2), partialPolyline(line, 0.5f))
    }

    @Test
    fun `short lines are returned as they are`() {
        assertEquals(emptyList<ChartPoint>(), partialPolyline(emptyList(), 0.5f))
        assertEquals(line.take(1), partialPolyline(line.take(1), 0.5f))
    }

    // -- easeOutCubic / staggeredProgress (list entrance) -------------------------

    @Test
    fun `ease out runs 0 to 1, starts fast and clamps`() {
        assertEquals(0f, easeOutCubic(0f), 0f)
        assertEquals(1f, easeOutCubic(1f), 0f)
        assertEquals(0.875f, easeOutCubic(0.5f), 0.0001f)
        assertEquals(0f, easeOutCubic(-1f), 0f)
        assertEquals(1f, easeOutCubic(2f), 0f)
    }

    @Test
    fun `a row is hidden before its turn and complete after it`() {
        assertEquals(0f, staggeredProgress(2, elapsedMillis = 69f, itemMillis = 300, stepMillis = 35), 0f)
        assertEquals(1f, staggeredProgress(2, elapsedMillis = 370f, itemMillis = 300, stepMillis = 35), 0f)
    }

    @Test
    fun `rows enter top to bottom`() {
        val at = (0 until 8).map { staggeredProgress(it, elapsedMillis = 150f, itemMillis = 300, stepMillis = 35) }
        assertTrue(at.zipWithNext().all { (a, b) -> a >= b })
        assertTrue(at.first() > at.last())
    }

    @Test
    fun `rows past the cap enter with the last staggered row`() {
        val last = staggeredProgress(MAX_STAGGERED_ROWS - 1, 400f, 300, 35)
        assertEquals(last, staggeredProgress(40, 400f, 300, 35), 0f)
    }

    @Test
    fun `no entrance time means rows are already in`() {
        assertEquals(1f, staggeredProgress(3, 0f, itemMillis = 0, stepMillis = 0), 0f)
    }

    @Test
    fun `fade-only entrance has every row together`() {
        val at = (0 until 5).map { staggeredProgress(it, 100f, itemMillis = 200, stepMillis = 0) }
        assertTrue(at.all { it == at.first() })
    }

    // -- tab pop / press squish -----------------------------------------------------

    @Test
    fun `a tab icon pops only when it becomes selected`() {
        assertTrue(shouldPop(wasSelected = false, selected = true))
        assertFalse(shouldPop(wasSelected = true, selected = true))
        assertFalse(shouldPop(wasSelected = true, selected = false))
        assertFalse(shouldPop(wasSelected = false, selected = false))
    }

    @Test
    fun `a card squishes only while pressed and never below half size`() {
        assertEquals(0.97f, pressScaleTarget(pressed = true, pressScale = 0.97f), 0f)
        assertEquals(1f, pressScaleTarget(pressed = false, pressScale = 0.97f), 0f)
        assertEquals(1f, pressScaleTarget(pressed = true, pressScale = 1f), 0f)
        assertEquals(0.5f, pressScaleTarget(pressed = true, pressScale = 0.1f), 0f)
    }
}
