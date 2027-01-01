package com.xemmy.mmbank.util

import org.junit.Assert.assertEquals
import org.junit.Test

class EmojiInputTest {

    @Test
    fun `a new emoji replaces the old one`() {
        assertEquals("🎉", EmojiInput.lastSymbol("👥🎉"))
        assertEquals("👥", EmojiInput.lastSymbol("👥"))
        assertEquals("b", EmojiInput.lastSymbol("ab"))
    }

    @Test
    fun `symbols made of several characters stay whole`() {
        val flag = "\uD83C\uDDE6\uD83C\uDDEA" // 🇦🇪
        assertEquals(flag, EmojiInput.lastSymbol(flag))
        assertEquals(flag, EmojiInput.lastSymbol("👥$flag"))
        val other = "\uD83C\uDDEC\uD83C\uDDE7" // 🇬🇧
        assertEquals("two flags in a row", other, EmojiInput.lastSymbol(flag + other))

        val family = "\uD83D\uDC68\u200D\uD83D\uDC69\u200D\uD83D\uDC67" // 👨‍👩‍👧
        assertEquals(family, EmojiInput.lastSymbol("🏠$family"))
        assertEquals("👍\uD83C\uDFFD", EmojiInput.lastSymbol("👥👍\uD83C\uDFFD"))
        assertEquals("✈\uFE0F", EmojiInput.lastSymbol("👥✈\uFE0F"))
        assertEquals("1\uFE0F\u20E3", EmojiInput.lastSymbol("👥1\uFE0F\u20E3"))
    }

    @Test
    fun `nothing typed is nothing`() {
        assertEquals("", EmojiInput.lastSymbol(""))
        assertEquals("", EmojiInput.lastSymbol("  "))
        assertEquals("🎉", EmojiInput.lastSymbol(" 🎉 "))
    }
}
