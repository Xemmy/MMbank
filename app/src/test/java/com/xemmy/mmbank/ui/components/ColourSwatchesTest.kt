package com.xemmy.mmbank.ui.components

import org.junit.Assert.assertEquals
import org.junit.Test

class ColourSwatchesTest {

    /** A swatch has no text, so its name is all TalkBack can say about it. */
    @Test
    fun `every swatch has a name of its own`() {
        val names = PRESET_COLORS.map { colourName(it) }
        assertEquals(emptyList<String>(), PRESET_COLORS.filter { colourName(it) == "Colour" })
        assertEquals("two swatches with one name: $names", names.size, names.toSet().size)
    }

    @Test
    fun `a colour from elsewhere is just a colour`() {
        assertEquals("Green", colourName("#4caf50"))
        assertEquals("Colour", colourName("#123456"))
    }
}
