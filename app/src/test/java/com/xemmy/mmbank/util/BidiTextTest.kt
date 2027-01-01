package com.xemmy.mmbank.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Names, amounts and dates stay readable where Arabic and English meet in one line. */
class BidiTextTest {
    private val shop = "متجر النور"
    private val refund = "−340.00 AED"

    private fun ltr(s: String) = "${BidiText.ISOLATE_LTR}$s${BidiText.POP}"
    private fun own(s: String) = "${BidiText.ISOLATE}$s${BidiText.POP}"

    @Test
    fun `a line knows whether it has arabic letters`() {
        assertTrue(BidiText.hasRtl("Paid at $shop"))
        assertFalse(BidiText.hasRtl("Carrefour, 12.50 AED"))
        assertFalse(BidiText.hasRtl(""))
    }

    @Test
    fun `a sentence reads the way its own words do`() {
        assertEquals(true, BidiText.readsRightToLeft("دُفع %1\$s"))
        assertEquals(false, BidiText.readsRightToLeft("Paid %1\$s"))
        // The s of a placeholder is not a word: only the screen can tell.
        assertNull(BidiText.readsRightToLeft("%1\$s · %2\$s"))
        assertNull(BidiText.readsRightToLeft("↓%1\$s%%"))
        assertEquals(false, BidiText.readsRightToLeft("%1\$s%% of income"))
    }

    @Test
    fun `only a piece against the line's direction is set apart`() {
        assertEquals(ltr(refund), BidiText.piece(refund, rightToLeft = true))
        assertEquals(ltr("Carrefour"), BidiText.piece("Carrefour", rightToLeft = true))
        assertEquals(shop, BidiText.piece(shop, rightToLeft = true))
        assertEquals("1,250", BidiText.piece("1,250", rightToLeft = true))
        assertEquals(own(shop), BidiText.piece(shop, rightToLeft = false))
        assertEquals(refund, BidiText.piece(refund, rightToLeft = false))
        assertEquals("", BidiText.piece("", rightToLeft = true))
    }

    @Test
    fun `english facts are joined as they are`() {
        assertEquals("Carrefour · 23 Dec", BidiText.join(listOf("Carrefour", "23 Dec"), rightToLeft = false))
        assertEquals("Carrefour · 23 Dec", BidiText.join(listOf("Carrefour", "23 Dec"), rightToLeft = true))
        assertEquals("one", BidiText.join(listOf("one"), rightToLeft = true))
    }

    @Test
    fun `an arabic shop does not swallow the date beside it`() {
        val line = BidiText.join(listOf(shop, "23 Dec", refund), rightToLeft = false)
        assertEquals("${own(shop)} · 23 Dec · $refund", line)
        val drawn = drawnOrder(line, rightToLeft = false)
        assertTrue(drawn, drawn.endsWith(" · 23 Dec · $refund"))
    }

    @Test
    fun `an amount keeps its sign and currency inside an arabic sentence`() {
        val line = BidiText.sentence("استرداد %1\$s من %2\$s في %3\$s", arrayOf(refund, "Carrefour", shop))
        assertEquals("استرداد ${ltr(refund)} من ${ltr("Carrefour")} في $shop", line)
        val drawn = drawnOrder(line, rightToLeft = true)
        assertTrue(drawn, refund in drawn && "Carrefour" in drawn)
        // Without the marks the sign and the currency change sides.
        assertFalse(refund in drawnOrder("استرداد $refund من Carrefour", rightToLeft = true))
    }

    @Test
    fun `a percentage stays in one piece`() {
        assertTrue("12%" in drawnOrder(BidiText.sentence("بنسبة %1\$s%% من الدخل", arrayOf("12")), rightToLeft = true))
        assertTrue("12%" in drawnOrder(BidiText.sentence("بنسبة %1\$d%% من الدخل", arrayOf(12)), rightToLeft = true))
        assertTrue("50%" in drawnOrder(BidiText.sentence("سقف البنوك 50%% من الدخل", emptyArray()), rightToLeft = true))
        assertTrue("3.5%" in drawnOrder(BidiText.sentence("ارتفع %1\$s اليوم", arrayOf("3.5%")), rightToLeft = true))
        assertEquals("12% of income", BidiText.sentence("%1\$s%% of income", arrayOf("12")))
    }

    @Test
    fun `a sentence inside a sentence is not set apart twice`() {
        val due = BidiText.sentence("تستحق في %1\$s", arrayOf("Dec 27"))
        val line = BidiText.sentence("دفعة %1\$s بمبلغ %2\$s %3\$s.", arrayOf("ENBD Card", refund, due))
        assertEquals(1 + 1, highestLevel(line, rightToLeft = true))
        val percent = BidiText.sentence("تغيّر %1\$s%%", arrayOf("−12"))
        assertEquals(1 + 1, highestLevel(percent, rightToLeft = true))
        assertTrue("−12%" in drawnOrder(percent, rightToLeft = true))
    }

    @Test
    fun `a sentence without words follows the screen`() {
        assertEquals("${ltr("Carrefour")} · $shop", BidiText.sentence("%1\$s · %2\$s", arrayOf("Carrefour", shop), screenRightToLeft = true))
        assertEquals("Carrefour · ${own(shop)}", BidiText.sentence("%1\$s · %2\$s", arrayOf("Carrefour", shop)))
    }

    @Test
    fun `an english sentence in an arabic app still reads left to right`() {
        assertEquals("Paid at ${own(shop)} on 23 Dec", BidiText.sentence("Paid at %1\$s on %2\$s", arrayOf(shop, "23 Dec"), screenRightToLeft = true))
    }

    @Test
    fun `numbers use the digits of the amounts and other values are printed as they are`() {
        assertEquals("خلال 3 أيام", BidiText.sentence("خلال %1\$d أيام", arrayOf(3)))
        assertEquals("خلال 3 أيام", BidiText.sentence("خلال %1\$s أيام", arrayOf(3L)))
        assertEquals("Couldn't save: null", BidiText.sentence("Couldn't save: %1\$s", arrayOf<Any?>(null)))
    }

    @Test
    fun `the place of an amount is left for the money sentence`() {
        val slot = "${BidiText.SLOT}0${BidiText.SLOT}"
        assertEquals("خرج $slot", BidiText.sentence("خرج %1\$s", arrayOf(slot)))
    }
}
