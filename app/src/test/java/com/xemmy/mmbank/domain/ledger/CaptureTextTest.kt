package com.xemmy.mmbank.domain.ledger

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CaptureTextTest {
    @Test fun layoutDoesNotChangeTheKey() {
        assertEquals(CaptureText.key("AED 4 at Salik"), CaptureText.key("  AED 4\nat   Salik "))
        assertEquals(CaptureText.key("رقم XXX810001"), CaptureText.key("رقمXXX810001"))
    }

    @Test fun bidiMarksAndZeroWidthCharactersAreIgnored() {
        assertEquals(CaptureText.key("AED 4 at Salik"), CaptureText.key("AED‏ 4 at‍ Salik؜"))
    }

    @Test fun arabicDigitsFoldToAscii() {
        assertEquals(CaptureText.key("AED 4 at Salik"), CaptureText.key("AED ٤ at Salik"))
    }

    @Test fun caseIsIgnored() {
        assertEquals(CaptureText.key("Nov 29 2026 10:08PM"), CaptureText.key("NOV 29 2026 10:08pm"))
    }

    @Test fun differentMessagesKeepDifferentKeys() {
        assertNotEquals(CaptureText.key("AED 4 at Salik gate 1"), CaptureText.key("AED 4 at Salik gate 2"))
        assertNotEquals(CaptureText.key("Nov 29 2026 10:08PM"), CaptureText.key("Nov 29 2026 10:15PM"))
    }

    @Test fun blankTextHasNoKeyAndNeverMatches() {
        assertEquals("", CaptureText.key(null))
        assertEquals("", CaptureText.key("  \n "))
        assertEquals("", CaptureText.hash(null))
        assertFalse(CaptureText.same(null, null))
        assertFalse(CaptureText.same("", " "))
    }

    @Test fun hashIsShortStableAndFollowsTheKey() {
        val h = CaptureText.hash("AED 4 at Salik")
        assertEquals(CaptureText.HASH_LENGTH, h.length)
        assertEquals(h, CaptureText.hash("AED\n4  at Salik"))
        assertNotEquals(h, CaptureText.hash("AED 5 at Salik"))
        assertTrue(CaptureText.same("AED 4 at Salik", "AED\n4 at Salik"))
    }
}
