package com.xemmy.mmbank.util

import java.util.Collections
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RememberedTest {

    @Test
    fun `each text is worked out once`() {
        val asked = mutableListOf<String>()
        val lengths = Remembered { text -> asked += text; text.length }
        assertEquals(listOf(4, 4, 4, 3), listOf("Noon", "Lulu", "Noon", "KFC").map(lengths::of))
        assertEquals(listOf("Noon", "Lulu", "KFC"), asked)
    }

    @Test
    fun `it never keeps more than its limit and goes on answering`() {
        var asked = 0
        val same = Remembered(limit = 10) { text -> asked++; text }
        repeat(100) { assertEquals("Shop $it", same.of("Shop $it")) }
        assertEquals("Shop 99", same.of("Shop 99"))
        assertEquals(100, asked)
    }

    @Test
    fun `many threads get the right answers`() {
        val upper = Remembered(limit = 50) { it.uppercase() }
        val wrong = Collections.synchronizedList(mutableListOf<String>())
        val threads = List(4) { n ->
            Thread {
                repeat(5_000) { i ->
                    val text = "shop ${(i * (n + 1)) % 120}"
                    if (upper.of(text) != text.uppercase()) wrong += text
                }
            }
        }
        threads.forEach(Thread::start)
        threads.forEach(Thread::join)
        assertTrue(wrong.toString(), wrong.isEmpty())
    }
}
