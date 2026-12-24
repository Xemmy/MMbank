package com.xemmy.mmbank.domain.backup

import com.xemmy.mmbank.ui.util.Say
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

    @Test fun keepIsAtLeastOne() {
        val names = listOf("mmbank-auto-20260101-1000.mmb", "mmbank-auto-20260108-1000.mmb")
        assertEquals(listOf("mmbank-auto-20260101-1000.mmb"), AutoBackupPolicy.toDelete(names, keep = 0))
    }

    @Test fun theLastAttemptIsWordedInTheAppsLanguage() {
        val arabic = object : Say {
            override fun invoke(key: String, english: String, vararg args: Any?): String = key + args.joinToString("") { ":$it" }
        }
        assertEquals("auto_backup_saved:a.mmb", AutoBackupPolicy.statusText(AutoBackupPolicy.SAVED + "a.mmb", arabic))
        assertEquals("auto_backup_failed:save_failed_space", AutoBackupPolicy.statusText(AutoBackupPolicy.FAILED + "NO_SPACE", arabic))
        // Text stored before 0.202.1 was the storage app's own; it is never shown.
        assertEquals("auto_backup_failed:save_failed_other", AutoBackupPolicy.statusText(AutoBackupPolicy.FAILED + "ENOENT x", arabic))
        assertEquals("Saved a.mmb", AutoBackupPolicy.statusText("Saved a.mmb"))
        assertEquals("", AutoBackupPolicy.statusText("", arabic))
    }

    @Test fun enablingNeedsFolderAndPassword() {
        assertFalse(AutoBackupPolicy.canEnable(null, "secret1"))
        assertFalse(AutoBackupPolicy.canEnable("content://x", "abc"))
        assertTrue(AutoBackupPolicy.canEnable("content://x", "secret1"))
    }
}
