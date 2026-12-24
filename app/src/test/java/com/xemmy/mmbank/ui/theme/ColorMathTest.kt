package com.xemmy.mmbank.ui.theme

import androidx.compose.ui.graphics.Color
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ColorMathTest {

    @Test
    fun `contrast of white and black is 21 in either order`() {
        assertEquals(21f, contrastRatio(Color.White, Color.Black), 0.01f)
        assertEquals(21f, contrastRatio(Color.Black, Color.White), 0.01f)
    }

    @Test
    fun `a colour against itself has contrast 1`() {
        val c = Color(0xFF29B6F6)
        assertEquals(1f, contrastRatio(c, c), 0.0001f)
    }

    @Test
    fun `mix returns its endpoints at 0 and 1 and is opaque`() {
        val a = Color(0xFF4CAF50)
        val b = Color(0xFF0B0E14)
        assertEquals(a, mixSrgb(a, b, 0f))
        assertEquals(b, mixSrgb(a, b, 1f))
        assertEquals(1f, mixSrgb(a.copy(alpha = 0.2f), b, 0.5f).alpha, 0f)
    }

    @Test
    fun `mix clamps t outside 0 to 1`() {
        val a = Color(0xFF4CAF50)
        val b = Color(0xFF0B0E14)
        assertEquals(a, mixSrgb(a, b, -3f))
        assertEquals(b, mixSrgb(a, b, 7f))
    }

    @Test
    fun `an already readable colour is kept`() {
        val blue = Color(0xFF29B6F6)
        val darkSurface = Color(0xFF131823)
        assertEquals(blue, readableOn(blue, listOf(darkSurface)))
    }

    @Test
    fun `yellow on white is darkened until it clears 3 to 1`() {
        val yellow = Color(0xFFFFCA28)
        assertTrue(contrastRatio(yellow, Color.White) < 3f)
        val out = readableOn(yellow, listOf(Color.White))
        assertTrue(contrastRatio(out, Color.White) >= 3f)
        assertTrue("darkened, not lightened", out.red < yellow.red)
    }

    @Test
    fun `a dark colour on a dark surface is lightened until it clears every background`() {
        val ink = Color(0xFF232A3A)
        val backgrounds = listOf(Color(0xFF131823), Color(0xFF1B2130))
        val out = readableOn(ink, backgrounds)
        backgrounds.forEach { assertTrue(contrastRatio(out, it) >= 3f) }
    }

    @Test
    fun `readable with no backgrounds returns the colour opaque`() {
        val c = Color(0xFF29B6F6).copy(alpha = 0.5f)
        assertEquals(1f, readableOn(c, emptyList()).alpha, 0f)
    }

    @Test
    fun `two greens are close in Oklab and a blue and a red are far`() {
        assertTrue(oklabDistance(Color(0xFF4CAF50), Color(0xFF66BB6A)) < 0.06f)
        assertTrue(oklabDistance(Color(0xFF29B6F6), Color(0xFFEF5350)) > 0.2f)
        assertEquals(0f, oklabDistance(Color(0xFF8D6E63), Color(0xFF8D6E63)), 0.00001f)
    }

    @Test
    fun `hex parsing accepts the usual forms`() {
        assertEquals(Color(0xFF4CAF50), colorFromHexOrNull("#4CAF50"))
        assertEquals(Color(0xFF4CAF50), colorFromHexOrNull("4caf50"))
        assertEquals(Color(0x804CAF50), colorFromHexOrNull("#804CAF50"))
        assertEquals(Color(0xFF4CAF50), colorFromHexOrNull("  #4CAF50 "))
    }

    @Test
    fun `malformed or missing hex gives null`() {
        assertNull(colorFromHexOrNull(null))
        assertNull(colorFromHexOrNull(""))
        assertNull(colorFromHexOrNull("#12345"))
        assertNull(colorFromHexOrNull("#GGGGGG"))
        assertNull(colorFromHexOrNull("#4CAF50FF00"))
    }
}
