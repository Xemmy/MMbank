package com.xemmy.mmbank.data.backup

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.xemmy.mmbank.MMBankApp
import com.xemmy.mmbank.domain.backup.AutoBackupPolicy
import com.xemmy.mmbank.domain.backup.BackupNotSetUpException
import com.xemmy.mmbank.domain.backup.PlaceGoneException
import com.xemmy.mmbank.domain.backup.SaveFailure
import java.time.ZoneId

/**
 * Opt-in weekly encrypted backup (see [AutoBackupPolicy]). Daily periodic work that does nothing until
 * a backup is due: it writes one `.mmb` file into the folder the user picked and removes the oldest
 * automatic files beyond [AutoBackupPolicy.KEEP]. A failure is recorded in the Settings status line and
 * retried on the next run; nothing is sent over the network.
 */
class AutoBackupWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val container = (applicationContext as? MMBankApp)?.container ?: return Result.success()
        val prefs = container.preferences
        if (!prefs.autoBackupEnabled) return Result.success()
        val now = System.currentTimeMillis()
        if (!AutoBackupPolicy.isDue(prefs.autoBackupLastAt, now)) return Result.success()
        runCatching {
            val password = container.credentialStore.autoBackupPassword
            if (!AutoBackupPolicy.canEnable(prefs.autoBackupFolderUri, password.orEmpty())) throw BackupNotSetUpException()
            val tree = Uri.parse(prefs.autoBackupFolderUri)
            val blob = container.backupManager.export(password!!.toCharArray())
            val name = AutoBackupPolicy.fileName(now, ZoneId.systemDefault())
            val resolver = applicationContext.contentResolver
            val parent = DocumentsContract.buildDocumentUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree))
            val created = DocumentsContract.createDocument(resolver, parent, "application/octet-stream", name)
                ?: throw PlaceGoneException()
            runCatching { resolver.openOutputStream(created)?.use { it.write(blob) } ?: throw PlaceGoneException() }
                .onFailure {
                    // Half a file can't be restored, yet it would count as the newest one kept.
                    runCatching { DocumentsContract.deleteDocument(resolver, created) }
                    throw it
                }
            prune(tree)
            prefs.autoBackupLastAt = now
            prefs.lastBackupAt = now
            prefs.autoBackupStatus = AutoBackupPolicy.SAVED + name
        }.onFailure {
            prefs.autoBackupStatus = AutoBackupPolicy.FAILED + SaveFailure.of(it).name
            container.recordError("AutoBackupWorker", it)
        }
        return Result.success()
    }

    /** Lists the folder and deletes the automatic files past the keep limit. */
    private fun prune(tree: Uri) {
        val resolver = applicationContext.contentResolver
        val children = DocumentsContract.buildChildDocumentsUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree))
        val found = mutableMapOf<String, Uri>()
        resolver.query(
            children,
            arrayOf(DocumentsContract.Document.COLUMN_DOCUMENT_ID, DocumentsContract.Document.COLUMN_DISPLAY_NAME),
            null, null, null,
        )?.use { c ->
            while (c.moveToNext()) {
                found[c.getString(1)] = DocumentsContract.buildDocumentUriUsingTree(tree, c.getString(0))
            }
        }
        AutoBackupPolicy.toDelete(found.keys.toList()).forEach { name ->
            runCatching { DocumentsContract.deleteDocument(resolver, found.getValue(name)) }
        }
    }

    companion object {
        const val WORK_NAME = "auto_backup"
    }
}
