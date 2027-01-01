package com.xemmy.mmbank.domain.backup

import java.time.LocalDate
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AutoBackupStateTest {
    private val day = 24L * 60 * 60 * 1000
    private val saved = LocalDate.of(2026, 12, 3).atTime(10, 5).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
    private val broken = AutoBackupState(enabled = true, lastAutoAt = saved, status = AutoBackupPolicy.FAILED + "NO_SPACE")

    @Test fun homeSpeaksOnlyOnceTheNewestCopyIsTooOld() {
        assertFalse(broken.needsAttention(saved + 8 * day))
        assertTrue(broken.needsAttention(saved + 9 * day))
        assertTrue(broken.copy(lastAutoAt = 0L).needsAttention(saved))
    }

    @Test fun homeIsQuietWhenSnoozedOffOrWorking() {
        val late = saved + 20 * day
        assertFalse(broken.needsAttention(late, snoozedUntil = late + 1))
        assertTrue(broken.needsAttention(late, snoozedUntil = late))
        assertFalse(broken.copy(enabled = false).needsAttention(late))
        assertFalse(broken.copy(status = AutoBackupPolicy.SAVED + "a.mmb").needsAttention(late))
    }

    @Test fun aFailureSaysWhyAndWhichCopyThereStillIs() {
        assertEquals(
            "There isn't enough free space. Free some up, or choose another place. Last one saved: 3 Dec 2026.",
            broken.failureText(),
        )
        assertTrue(broken.copy(lastAutoAt = 0L).failureText()!!.endsWith("None has been saved yet."))
        // Text stored before 0.202.1 was the storage app's own; it is never shown.
        assertEquals(SaveFailure.OTHER, broken.copy(status = AutoBackupPolicy.FAILED + "ENOENT x").failure)
    }

    @Test fun thePageSaysHowItIsGoing() {
        val good = AutoBackupState(enabled = true, lastAutoAt = saved, status = AutoBackupPolicy.SAVED + "a.mmb")
        assertEquals("Last automatic backup: 3 Dec 2026, 10:05", good.line())
        assertEquals("Saving a backup…", broken.copy(running = true).line())
        assertNull("the banner says it", broken.line())
        assertNull(good.copy(enabled = false).line())
        assertNull(AutoBackupState(enabled = true).line())
    }
}
