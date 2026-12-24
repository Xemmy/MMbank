package com.xemmy.mmbank.data.backup

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import com.xemmy.mmbank.domain.backup.AutoBackupPolicy
import com.xemmy.mmbank.domain.backup.PlaceGoneException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Writes the automatic backups into the folder the user picked with Android's own folder list. */
class BackupFolderFiles(private val context: Context) : BackupFolder {

    override suspend fun save(folderUri: String, name: String, bytes: ByteArray) = withContext(Dispatchers.IO) {
        val tree = Uri.parse(folderUri)
        val resolver = context.contentResolver
        val parent = DocumentsContract.buildDocumentUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree))
        val created = DocumentsContract.createDocument(resolver, parent, "application/octet-stream", name)
            ?: throw PlaceGoneException()
        try {
            resolver.openOutputStream(created)?.use { it.write(bytes) } ?: throw PlaceGoneException()
        } catch (e: Throwable) {
            // Half a file can't be restored, yet it would count as the newest one kept.
            runCatching { DocumentsContract.deleteDocument(resolver, created) }
            throw e
        }
    }

    override suspend fun prune(folderUri: String) = withContext(Dispatchers.IO) {
        val tree = Uri.parse(folderUri)
        val resolver = context.contentResolver
        val children = DocumentsContract.buildChildDocumentsUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree))
        val found = mutableMapOf<String, Uri>()
        resolver.query(
            children,
            arrayOf(DocumentsContract.Document.COLUMN_DOCUMENT_ID, DocumentsContract.Document.COLUMN_DISPLAY_NAME),
            null, null, null,
        )?.use { c ->
            while (c.moveToNext()) {
                found[c.getString(1).orEmpty()] = DocumentsContract.buildDocumentUriUsingTree(tree, c.getString(0))
            }
        }
        AutoBackupPolicy.toDelete(found.keys.toList()).forEach { name ->
            runCatching { DocumentsContract.deleteDocument(resolver, found.getValue(name)) }
        }
    }
}
