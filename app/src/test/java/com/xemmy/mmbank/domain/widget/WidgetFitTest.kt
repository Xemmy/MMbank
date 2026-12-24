package com.xemmy.mmbank.domain.widget

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WidgetFitTest {

    /** Every letter is half its size wide; a line is a quarter taller than its size. */
    private val ruler = TextRuler { text, sp, _, maxWidth ->
        val width = text.length * sp / 2f
        val lines = if (maxWidth == null) 1 else kotlin.math.ceil(width / maxWidth).toInt().coerceAtLeast(1)
        TextBox(minOf(width, maxWidth ?: width), lines * sp * 1.25f)
    }

    private fun space(width: Float, height: Float) = WidgetSpace(width, height, 12f, 8f)

    private val layouts = listOf(
        WidgetFit.Layout("all", 60f, smallest = 20),
        WidgetFit.Layout("title", 20f, smallest = 14),
        WidgetFit.Layout("figure", 0f, smallest = 12),
    )

    @Test fun plentyOfRoomShowsEverythingWithTheLargestFigure() {
        val fit = WidgetFit.pick(layouts, listOf("1,234.50 AED"), space(300f, 200f), ruler)
        assertEquals("all", fit.parts)
        assertEquals(WidgetFit.HEADLINE_SIZES.first(), fit.sp)
    }

    @Test fun theFigureGivesWayBeforeTheRestDoes() {
        // 60 for the parts leaves 30, so the figure is 24 (30 tall) rather than the parts being dropped.
        assertEquals(WidgetFit.Fit("all", "1,234.50 AED", 24), WidgetFit.pick(layouts, listOf("1,234.50 AED"), space(300f, 90f), ruler))
        // Below 20 the figure would be too small beside that much: the parts go.
        assertEquals("title", WidgetFit.pick(layouts, listOf("1,234.50 AED"), space(300f, 80f), ruler).parts)
        assertEquals("figure", WidgetFit.pick(layouts, listOf("1,234.50 AED"), space(300f, 30f), ruler).parts)
    }

    @Test fun nothingEverTakesMoreThanTheRoomThereIs() {
        for (width in 60..360 step 20) for (height in 20..240 step 10) {
            val room = space(width.toFloat(), height.toFloat())
            val fit = WidgetFit.pick(layouts, listOf("1,234.50 AED", "1,235 AED"), room, ruler)
            val figure = ruler.measure(fit.headline, fit.sp, true, null)
            assertTrue("$width x $height: too tall", figure.height + layouts.first { it.parts == fit.parts }.height <= room.height)
            if (width >= 80) assertTrue("$width x $height: too wide", figure.width <= room.width)
        }
    }

    @Test fun centsAreDroppedOnlyWhenTheFigureWouldBeSmall() {
        val figures = listOf("1,234,567.50 AED", "1,234,568 AED")
        // 16 letters: at 20 they need 160.
        assertEquals("1,234,567.50 AED", WidgetFit.pick(layouts, figures, space(160f, 200f), ruler).headline)
        assertEquals("1,234,568 AED", WidgetFit.pick(layouts, figures, space(150f, 200f), ruler).headline)
    }

    @Test fun aFigureTooLongForEveryPreferredSizeStillKeepsTheRestInPlace() {
        // At most 14 fits the width: the richest layout's "at least 20" can't be met by any layout.
        val fit = WidgetFit.pick(layouts, listOf("1,234,567,890.00 AED"), space(140f, 200f), ruler)
        assertEquals("all", fit.parts)
        assertEquals(14, fit.sp)
    }

    @Test fun rowsThatFit() {
        val five = List(5) { 20f }
        assertEquals(3, WidgetFit.rows(five, gap = 5f, height = 70f))
        assertEquals(2, WidgetFit.rows(five, gap = 5f, height = 69f))
        assertEquals(5, WidgetFit.rows(five, gap = 5f, height = 500f))
        assertEquals(0, WidgetFit.rows(five, gap = 5f, height = 19f))
        assertEquals(0, WidgetFit.rows(emptyList(), gap = 5f, height = 100f))
    }

    @Test fun oneTallRowDoesNotCostTheOthersTheirPlace() {
        // An Arabic name further down: the first three still fit, the fourth does not.
        val heights = listOf(20f, 20f, 20f, 40f)
        assertEquals(3, WidgetFit.rows(heights, gap = 5f, height = 114f))
        assertEquals(4, WidgetFit.rows(heights, gap = 5f, height = 115f))
        assertEquals(115f, WidgetFit.rowsHeight(heights, gap = 5f), 0f)
        assertEquals(0f, WidgetFit.rowsHeight(emptyList(), gap = 5f), 0f)
    }

    @Test fun aFigureThatFitsNowhereIsTheShortestOne() {
        val fit = WidgetFit.pick(layouts, listOf("1,234,567.50 AED", "1,234,568 AED"), space(40f, 60f), ruler)
        assertEquals("1,234,568 AED", fit.headline)
        assertEquals(WidgetFit.HEADLINE_SIZES.last(), fit.sp)
    }

    @Test fun theLongestWordingThatFitsIsUsed() {
        val texts = listOf("Left to spend today", "Left today")
        assertEquals("Left to spend today", WidgetFit.firstThatFits(texts, 10, false, 95f, ruler))
        assertEquals("Left today", WidgetFit.firstThatFits(texts, 10, false, 94f, ruler))
        assertNull(WidgetFit.firstThatFits(texts, 10, false, 40f, ruler))
    }

    @Test fun aLongNameIsCutWithDots() {
        assertEquals("Groceries", WidgetFit.oneLine("Groceries", 10, false, 45f, ruler))
        assertEquals("Groce…", WidgetFit.oneLine("Groceries", 10, false, 30f, ruler))
        // No space before the dots, and never half an emoji.
        assertEquals("Big…", WidgetFit.oneLine("Big shopping", 10, false, 25f, ruler))
        assertEquals("a…", WidgetFit.oneLine("a🛒🛒🛒", 10, false, 15f, ruler))
        assertEquals("…", WidgetFit.oneLine("Groceries", 10, false, 1f, ruler))
    }

    @Test fun aShortWidgetKeepsItsHeightForTheFigures() {
        assertEquals(WidgetSpace(156f, 52f, 12f, 4f), WidgetSpace.of(180f, 60f))
        assertEquals(WidgetSpace(238f, 128f, 16f, 16f), WidgetSpace.of(270f, 160f))
        assertEquals(0f, WidgetSpace.of(10f, 4f).width, 0f)
    }
}
