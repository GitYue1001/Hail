package com.aistra.hail.utils

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class LocalBackupStoreTest {
    @Test
    fun findsExistingBackupFile() {
        val entries = listOf(
            BackupDocumentEntry("doc-1", "notes.json", LocalBackupStore.MIME_TYPE),
            BackupDocumentEntry("doc-2", LocalBackupStore.FILE_NAME, LocalBackupStore.MIME_TYPE)
        )
        assertEquals("doc-2", findBackupDocumentId(entries))
    }

    @Test
    fun ignoresDirectoryWithBackupFileName() {
        val entries = listOf(
            BackupDocumentEntry("doc-1", LocalBackupStore.FILE_NAME, LocalBackupStore.MIME_TYPE_DIR)
        )
        assertNull(findBackupDocumentId(entries))
    }

    @Test
    fun returnsNullWhenBackupFileIsMissing() {
        assertNull(findBackupDocumentId(emptyList()))
    }
}
