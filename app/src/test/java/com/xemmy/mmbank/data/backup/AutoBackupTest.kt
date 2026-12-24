package com.xemmy.mmbank.data.backup

import com.xemmy.mmbank.domain.backup.AutoBackupMemory
import com.xemmy.mmbank.domain.backup.PlaceGoneException
import com.xemmy.mmbank.domain.backup.SaveFailure
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.yield
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AutoBackupTest {
    private val day = 24L * 60 * 60 * 1000
    private var now = 1_000 * day

    private class Memory : AutoBackupMemory {
        override var autoBackupEnabled = true
        override var autoBackupFolderUri = "content://folder"
        override var autoBackupLastAt = 0L
        override var autoBackupStatus = ""
        override var lastBackupAt = 0L
    }

    private class Folder : BackupFolder {
        val saved = mutableListOf<String>()
        var saving: suspend () -> Unit = {}
        var pruning: () -> Unit = {}
        override suspend fun save(folderUri: String, name: String, bytes: ByteArray) {
            saving()
            saved += name
        }
        override suspend fun prune(folderUri: String) = pruning()
    }

    private val memory = Memory()
    private val folder = Folder()
    private val logged = mutableListOf<String>()
    private var password: String? = "secret1"
    private val backup by lazy {
        AutoBackup(memory, { password }, { "$it".toByteArray() }, folder, { what, _ -> logged += what }, { now })
    }

    private suspend fun failure(block: suspend () -> Unit): Throwable? =
        try { block(); null } catch (e: Throwable) { e }

    @Test fun savesWhenDueAndRemembersIt() = runBlocking {
        assertTrue(backup.run())
        assertEquals(1, folder.saved.size)
        assertEquals(now, memory.autoBackupLastAt)
        assertEquals(now, backup.state.value.lastAnyAt)
        assertNull(backup.state.value.failure)
        assertFalse(backup.state.value.running)
        now += 6 * day
        assertFalse(backup.run())
        assertTrue(backup.run(force = true))
        assertEquals(2, folder.saved.size)
    }

    @Test fun nothingIsSavedWhileItIsOff() = runBlocking {
        memory.autoBackupEnabled = false
        assertFalse(backup.run(force = true))
        backup.runIfOverdue()
        assertTrue(folder.saved.isEmpty())
    }

    @Test fun aFailureIsRememberedAndTheNextGoodOneClearsIt() = runBlocking {
        folder.saving = { throw PlaceGoneException() }
        assertTrue(failure { backup.run() } is PlaceGoneException)
        assertEquals(SaveFailure.PLACE_GONE, backup.state.value.failure)
        assertFalse(backup.state.value.running)
        assertEquals(0L, memory.autoBackupLastAt)
        folder.saving = {}
        assertTrue(backup.run())
        assertNull(backup.state.value.failure)
    }

    @Test fun aMissingPasswordIsAFailureThatSaysSo() = runBlocking {
        password = null
        failure { backup.run() }
        assertEquals(SaveFailure.NOT_SET_UP, backup.state.value.failure)
    }

    @Test fun beingStoppedByAndroidIsNoFailure() = runBlocking {
        folder.saving = { throw CancellationException("stopped") }
        assertTrue(failure { backup.run() } is CancellationException)
        assertNull(backup.state.value.failure)
        assertFalse(backup.state.value.running)
    }

    @Test fun aSavedBackupStaysSavedWhenTheOldOnesCannotBeRemoved() = runBlocking {
        folder.pruning = { throw IOException("no list") }
        assertTrue(backup.run())
        assertEquals(now, memory.autoBackupLastAt)
        assertNull(backup.state.value.failure)
        assertEquals(listOf("AutoBackup.prune"), logged)
    }

    @Test fun twoAtOnceSaveOne() = runBlocking {
        folder.saving = { yield() }
        val both = listOf(async { backup.run() }, async { backup.run() }).map { it.await() }
        assertEquals(listOf(true, false), both)
        assertEquals(1, folder.saved.size)
    }

    @Test fun openingTheAppMakesUpForALateOneAndDoesNotKeepTrying() = runBlocking {
        memory.autoBackupLastAt = now - 7 * day
        backup.runIfOverdue()
        assertTrue("the background work still has a day", folder.saved.isEmpty())
        now += day
        folder.saving = { throw PlaceGoneException() }
        assertTrue(failure { backup.runIfOverdue() } is PlaceGoneException)
        folder.saving = {}
        now += 60_000
        backup.runIfOverdue()
        assertTrue(folder.saved.isEmpty())
        now += 6 * 60 * 60 * 1000
        backup.runIfOverdue()
        assertEquals(1, folder.saved.size)
    }

    @Test fun aChangedSettingIsReadAgain() {
        assertTrue(backup.state.value.enabled)
        memory.autoBackupEnabled = false
        backup.refresh()
        assertFalse(backup.state.value.enabled)
    }
}
