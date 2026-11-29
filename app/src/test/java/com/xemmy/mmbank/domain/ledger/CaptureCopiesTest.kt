package com.xemmy.mmbank.domain.ledger

import com.xemmy.mmbank.domain.ledger.CaptureCopies.Copy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class CaptureCopiesTest {
    @Test fun noCopiesIsNull() {
        assertNull(CaptureCopies.encode(emptyList()))
        assertEquals(emptyList<Copy>(), CaptureCopies.parse(null))
        assertEquals(emptyList<Copy>(), CaptureCopies.parse(""))
    }

    @Test fun roundTrips() {
        val copies = listOf(Copy("push:com.google.android.apps.messaging", "aaaa"), Copy("sms", "bbbb"))
        assertEquals(copies, CaptureCopies.parse(CaptureCopies.encode(copies)))
    }

    @Test fun anExactCopyIsNotAppendedTwice() {
        val once = CaptureCopies.append(null, Copy("sms", "aaaa"))
        assertEquals(once, CaptureCopies.append(once, Copy("sms", "aaaa")))
        assertEquals(2, CaptureCopies.parse(CaptureCopies.append(once, Copy("sms", "cccc"))).size)
    }

    @Test fun keepsTheMostRecentEight() {
        var stored: String? = null
        for (i in 1..12) stored = CaptureCopies.append(stored, Copy("push:app$i", "h$i"))
        val parsed = CaptureCopies.parse(stored)
        assertEquals(CaptureCopies.MAX, parsed.size)
        assertEquals("push:app12", parsed.last().channel)
        assertEquals("push:app5", parsed.first().channel)
    }

    @Test fun malformedLinesAreSkipped() {
        assertEquals(listOf(Copy("sms", "aaaa")), CaptureCopies.parse("garbage\n|nochannel\nsms|aaaa"))
    }
}
