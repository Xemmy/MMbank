package com.xemmy.mmbank.data.backup

import com.xemmy.mmbank.domain.backup.AutoBackupMemory
import com.xemmy.mmbank.domain.backup.AutoBackupPolicy
import com.xemmy.mmbank.domain.backup.AutoBackupState
import com.xemmy.mmbank.domain.backup.BackupNotSetUpException
import com.xemmy.mmbank.domain.backup.SaveFailure
import java.time.ZoneId
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** The folder the automatic backups go to; the app's is [BackupFolderFiles]. */
interface BackupFolder {
    /** Writes one whole file, or leaves none behind and throws. */
    suspend fun save(folderUri: String, name: String, bytes: ByteArray)

    /** Deletes the automatic files past the keep limit. */
    suspend fun prune(folderUri: String)
}

/**
 * The opt-in weekly encrypted backup (0.203.0), one place for all who start one: the daily
 * [AutoBackupWorker], "Back up now", switching it on, a new folder, and the app being opened with one
 * overdue. One runs at a time, how it went is remembered, and [state] tells every page that shows it.
 */
class AutoBackup(
    private val memory: AutoBackupMemory,
    private val password: () -> String?,
    private val export: suspend (CharArray) -> ByteArray,
    private val folder: BackupFolder,
    private val log: (String, Throwable) -> Unit,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    private val mutex = Mutex()
    private val _state = MutableStateFlow(read(running = false))
    val state: StateFlow<AutoBackupState> = _state.asStateFlow()
    private var lastOverdueTry = 0L

    /** Reads what is stored again, after a setting changed or a copy was saved by hand. */
    fun refresh() {
        _state.value = read(running = _state.value.running)
    }

    /**
     * Saves a backup when one is due, or right away with [force]. True when one was saved, false when it
     * is off or not due. A failure is remembered for [state] and thrown.
     */
    suspend fun run(force: Boolean = false): Boolean = mutex.withLock {
        val now = clock()
        if (!memory.autoBackupEnabled) return false
        if (!force && !AutoBackupPolicy.isDue(memory.autoBackupLastAt, now)) return false
        _state.value = read(running = true)
        try {
            save(now)
        } catch (e: CancellationException) {
            // Android stopped the work; that says nothing about the folder.
            throw e
        } catch (e: Throwable) {
            memory.autoBackupStatus = AutoBackupPolicy.FAILED + SaveFailure.of(e).name
            throw e
        } finally {
            _state.value = read(running = false)
        }
        true
    }

    /**
     * The app was opened: some phones never let the background work run, so a backup more than a day late is
     * made now. A failing folder is tried again only every few hours.
     */
    suspend fun runIfOverdue() {
        val now = clock()
        if (!memory.autoBackupEnabled) return
        if (!AutoBackupPolicy.isDue(memory.autoBackupLastAt, now, AutoBackupPolicy.INTERVAL_DAYS + 1)) return
        if (now - lastOverdueTry in 0 until RETRY_MILLIS) return
        lastOverdueTry = now
        run()
    }

    private suspend fun save(now: Long) {
        val secret = password()
        val folderUri = memory.autoBackupFolderUri
        if (secret == null || !AutoBackupPolicy.canEnable(folderUri, secret)) throw BackupNotSetUpException()
        val name = AutoBackupPolicy.fileName(now, ZoneId.systemDefault())
        folder.save(folderUri, name, export(secret.toCharArray()))
        memory.autoBackupLastAt = now
        memory.lastBackupAt = now
        memory.autoBackupStatus = AutoBackupPolicy.SAVED + name
        // The new file is safe; not being able to tidy up the old ones doesn't undo that.
        try {
            folder.prune(folderUri)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            log("AutoBackup.prune", e)
        }
    }

    private fun read(running: Boolean) = AutoBackupState(
        enabled = memory.autoBackupEnabled,
        lastAutoAt = memory.autoBackupLastAt,
        lastAnyAt = memory.lastBackupAt,
        status = memory.autoBackupStatus,
        running = running,
    )

    private companion object {
        const val RETRY_MILLIS = 6L * 60 * 60 * 1000
    }
}
