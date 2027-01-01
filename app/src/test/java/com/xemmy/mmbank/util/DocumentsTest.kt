package com.xemmy.mmbank.util

import java.io.FileNotFoundException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test

class DocumentsTest {

    @Test
    fun `an earlier longer file is emptied first`() {
        val asked = mutableListOf<String>()
        assertEquals("stream", openToReplace { mode -> asked += mode; "stream" })
        assertEquals(listOf("wt"), asked)
    }

    @Test
    fun `a storage app that can't empty a file is still written to`() {
        assertEquals("w", openToReplace { mode -> if (mode == "wt") throw UnsupportedOperationException() else mode })
        assertEquals("w", openToReplace { mode -> mode.takeIf { it == "w" } })
    }

    @Test
    fun `a file that can't be opened at all says why`() {
        assertThrows(FileNotFoundException::class.java) { openToReplace<String> { throw FileNotFoundException("gone") } }
        assertNull(openToReplace<String> { null })
    }
}
