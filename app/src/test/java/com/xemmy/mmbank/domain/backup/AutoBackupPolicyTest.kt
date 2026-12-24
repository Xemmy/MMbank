package com.xemmy.mmbank.domain.backup

import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AutoBackupPolicyTest {
    private val day = 24L * 60 * 60 * 1000

    @Test fun neverBackedUpIsDue() = assertTrue(AutoBackupPolicy.isDue(0L, 1_000L))

    @Test fun dueOnlyAfterAFullInterval() {
        val last = 100 * day
        assertFalse(AutoBackupPolicy.isDue(last, last + 6 * day))
        assertTrue(AutoBackupPolicy.isDue(last, last + 7 * day))
    }

    @Test fun clockMovedBackwardsIsDue() = assertTrue(AutoBackupPolicy.isDue(500 * day, 400 * day))

    @Test fun fileNameIsStampedAndRecognised() {
        val name = AutoBackupPolicy.fileName(0L, ZoneId.of("UTC"))
        assertEquals("mmbank-auto-19700101-0000.mmb", name)
        assertTrue(AutoBackupPolicy.isAutoFile(name))
    }

    @Test fun handMadeBackupsAreNotAutoFiles() {
        assertFalse(AutoBackupPolicy.isAutoFile("mmbank-backup-20260101-1200.mmb"))
        assertFalse(AutoBackupPolicy.isAutoFile("mmbank-auto-20260101-1200.mmb.bak"))
    }

    @Test fun oldestAutoFilesAreDeletedAndOthersKept() {
        val names = listOf(
            "mmbank-auto-20260101-1000.mmb", "mmbank-auto-20260108-1000.mmb", "mmbank-auto-20260115-1000.mmb",
            "mmbank-auto-20260122-1000.mmb", "mmbank-auto-20260129-1000.mmb", "mmbank-backup-20250101-1200.mmb",
        )
        assertEquals(listOf("mmbank-auto-20260101-1000.mmb"), AutoBackupPolicy.toDelete(names))
    }

    @Test fun severalCopiesInOneDayDoNotPushOutTheOlderWeeks() {
        val weeks = listOf("20260101", "20260108", "20260115").map { "mmbank-auto-$it-1000.mmb" }
        val today = listOf("0900", "1000", "1100", "1200", "1300").map { "mmbank-auto-20260122-$it.mmb" }
        assertEquals(listOf(today.first()), AutoBackupPolicy.toDelete(weeks + today))
    }

    @Test fun keepIsAtLeastOne() {
        val names = listOf("mmbank-auto-20260101-1000.mmb", "mmbank-auto-20260108-1000.mmb")
        assertEquals(listOf("mmbank-auto-20260101-1000.mmb"), AutoBackupPolicy.toDelete(names, keep = 0))
    }

    @Test fun aSecondFileInTheSameMinuteIsAnAutoFileToo() {
        val twin = "mmbank-auto-20260101-1000 (1).mmb"
        assertTrue(AutoBackupPolicy.isAutoFile(twin))
        assertEquals(listOf(twin), AutoBackupPolicy.toDelete(listOf(twin, "mmbank-auto-20260108-1000.mmb"), keep = 1))
    }

    @Test fun enablingNeedsFolderAndPassword() {
        assertFalse(AutoBackupPolicy.canEnable(null, "secret1"))
        assertFalse(AutoBackupPolicy.canEnable("content://x", "abc"))
        assertTrue(AutoBackupPolicy.canEnable("content://x", "secret1"))
    }
}
