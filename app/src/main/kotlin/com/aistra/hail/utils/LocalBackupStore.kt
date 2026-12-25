package com.aistra.hail.utils

import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import com.aistra.hail.HailApp.Companion.app
import java.io.IOException

internal data class BackupDocumentEntry(val id: String, val name: String, val mimeType: String)

internal fun findBackupDocumentId(entries: List<BackupDocumentEntry>): String? =
    entries.firstOrNull { it.name == LocalBackupStore.FILE_NAME && it.mimeType != LocalBackupStore.MIME_TYPE_DIR }?.id

object LocalBackupStore {
    const val FILE_NAME = "hail-backup.json"
    const val MIME_TYPE = "application/json"
    const val MIME_TYPE_DIR = "vnd.android.document/directory"
    private const val READ_WRITE_FLAGS = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION

    fun hasAccess(treeUri: Uri): Boolean = app.contentResolver.persistedUriPermissions.any {
        it.uri == treeUri && it.isReadPermission && it.isWritePermission
    }

    fun takeAccess(treeUri: Uri) {
        app.contentResolver.takePersistableUriPermission(treeUri, READ_WRITE_FLAGS)
        check(hasAccess(treeUri)) { "Backup folder permission was not persisted" }
    }

    fun displayName(treeUri: Uri): String? {
        val docUri = DocumentsContract.buildDocumentUriUsingTree(
            treeUri, DocumentsContract.getTreeDocumentId(treeUri)
        )
        return app.contentResolver.query(
            docUri, arrayOf(DocumentsContract.Document.COLUMN_DISPLAY_NAME), null, null, null
        )?.use { cursor ->
            if (cursor.moveToFirst() && !cursor.isNull(0)) cursor.getString(0) else null
        }
    }

    fun writeBackup(treeUri: Uri, json: String) {
        val resolver = app.contentResolver
        val treeDocumentId = DocumentsContract.getTreeDocumentId(treeUri)
        val parentUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, treeDocumentId)
        val existingId = findChildBackup(treeUri, treeDocumentId)
        val documentUri = if (existingId != null) {
            DocumentsContract.buildDocumentUriUsingTree(treeUri, existingId)
        } else {
            DocumentsContract.createDocument(resolver, parentUri, MIME_TYPE, FILE_NAME)
                ?: throw IOException("Unable to create backup file")
        }
        resolver.openOutputStream(documentUri, "wt")?.use { out ->
            out.write(json.toByteArray(Charsets.UTF_8))
        } ?: throw IOException("Unable to open backup file")
    }

    private fun findChildBackup(treeUri: Uri, parentId: String): String? {
        val resolver = app.contentResolver
        val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, parentId)
        val entries = mutableListOf<BackupDocumentEntry>()
        resolver.query(
            childrenUri,
            arrayOf(
                DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                DocumentsContract.Document.COLUMN_MIME_TYPE
            ),
            null, null, null
        )?.use { cursor ->
            val idIndex = cursor.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
            val nameIndex = cursor.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
            val mimeIndex = cursor.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_MIME_TYPE)
            while (cursor.moveToNext()) {
                entries += BackupDocumentEntry(
                    cursor.getString(idIndex),
                    cursor.getString(nameIndex).orEmpty(),
                    cursor.getString(mimeIndex).orEmpty()
                )
            }
        }
        return findBackupDocumentId(entries)
    }
}
