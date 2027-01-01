package com.xemmy.mmbank.domain.backup

import java.io.FileNotFoundException
import java.io.IOException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class SaveFailureTest {

    @Test
    fun `the storage app's error becomes a reason`() {
        assertEquals(SaveFailure.NO_SPACE, SaveFailure.of(IOException("write failed: ENOSPC (No space left on device)")))
        assertEquals(SaveFailure.NO_SPACE, SaveFailure.of(IllegalStateException("x", IOException("No space left on device"))))
        assertEquals(SaveFailure.NO_ACCESS, SaveFailure.of(SecurityException("Permission Denial: writing")))
        assertEquals(SaveFailure.NO_ACCESS, SaveFailure.of(FileNotFoundException("open failed: EACCES (Permission denied)")))
        assertEquals(SaveFailure.PLACE_GONE, SaveFailure.of(FileNotFoundException("No root for primary")))
        assertEquals(SaveFailure.PLACE_GONE, SaveFailure.of(PlaceGoneException()))
        assertEquals(SaveFailure.NOT_SET_UP, SaveFailure.of(BackupNotSetUpException()))
        assertEquals(SaveFailure.OTHER, SaveFailure.of(IllegalStateException()))
    }

    @Test
    fun `a stored reason is read back, and older text never shown`() {
        SaveFailure.entries.forEach { assertEquals(it, SaveFailure.fromStored(it.name)) }
        assertEquals(SaveFailure.OTHER, SaveFailure.fromStored("Folder or password missing"))
        assertFalse(SaveFailure.entries.any { it.text().isBlank() })
    }
}
