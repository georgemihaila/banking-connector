package com.example.moneymatterconnector.backup

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.Instant

class DriveBackupListTest {

    @Test
    fun listKeepsOnlyTheAppsBackupsAndReadsSizeAndTime() {
        val json = """
            {"files": [
              {"id": "a1", "name": "banking-connector-backup-20261204-2135.json",
               "size": "2048", "createdTime": "2026-12-04T21:35:10.123Z"},
              {"id": "b2", "name": "notes.txt", "size": "10", "createdTime": "2026-12-01T10:00:00Z"},
              {"id": "c3", "name": "banking-connector-backup-20261101-0900.json", "createdTime": "not a time"}
            ]}
        """.trimIndent()

        val files = DriveBackupApi.parseList(json)

        assertEquals(listOf("a1", "c3"), files.map { it.id })
        assertEquals(2048L, files[0].sizeBytes)
        assertEquals(Instant.parse("2026-12-04T21:35:10.123Z"), files[0].createdAt)
        // A missing size reads as 0, and an unreadable time as unknown, instead of failing the whole list.
        assertEquals(0L, files[1].sizeBytes)
        assertNull(files[1].createdAt)
    }

    @Test
    fun emptyFolderGivesAnEmptyList() {
        assertEquals(emptyList<DriveBackup>(), DriveBackupApi.parseList("{}"))
    }

    @Test
    fun defaultFileNameUsesTheAgreedPattern() {
        val name = BackupFormat.defaultFileName(java.time.LocalDateTime.of(2026, 12, 4, 21, 35))
        assertEquals("banking-connector-backup-20261204-2135.json", name)
    }
}
