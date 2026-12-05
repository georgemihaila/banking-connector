package com.example.bankingconnector.backup

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Duration
import java.time.LocalDateTime
import java.time.Instant

class DailyBackupPolicyTest {

    @Test
    fun beforeThreeAmWaitsUntilThreeAmToday() {
        val now = LocalDateTime.of(2026, 12, 5, 1, 30)
        assertEquals(Duration.ofMinutes(90), DailyBackupPolicy.delayUntilNextRun(now))
    }

    @Test
    fun afterThreeAmWaitsUntilThreeAmTomorrow() {
        val now = LocalDateTime.of(2026, 12, 5, 10, 0)
        assertEquals(Duration.ofHours(17), DailyBackupPolicy.delayUntilNextRun(now))
    }

    @Test
    fun exactlyThreeAmWaitsAFullDay() {
        val now = LocalDateTime.of(2026, 12, 5, 3, 0)
        assertEquals(Duration.ofDays(1), DailyBackupPolicy.delayUntilNextRun(now))
    }

    @Test
    fun runAcrossMonthEndLandsOnTheFirst() {
        val now = LocalDateTime.of(2026, 12, 31, 23, 0)
        assertEquals(Duration.ofHours(4), DailyBackupPolicy.delayUntilNextRun(now))
    }

    @Test
    fun autoFileNameCarriesThePrefixAndInfix() {
        val name = BackupFormat.autoFileName(LocalDateTime.of(2026, 12, 5, 3, 0))
        assertEquals("banking-connector-backup-auto-20261205-0300.json", name)
        assertTrue(BackupFormat.isAutoFileName(name))
        assertFalse(BackupFormat.isAutoFileName(BackupFormat.defaultFileName(LocalDateTime.of(2026, 12, 5, 3, 0))))
    }

    @Test
    fun driveCopiesOutsideTheNewestSevenAreDeleted() {
        val daily = (1..9).map { day -> drive("daily$day", BackupFormat.autoFileName(LocalDateTime.of(2026, 12, day, 3, 0))) }
        val toDelete = DailyBackupPolicy.driveCopiesToDelete(daily.shuffled())
        assertEquals(listOf("daily2", "daily1"), toDelete.map { it.id })
    }

    @Test
    fun manualCopiesAreNeverDeleted() {
        val manual = (1..10).map { day ->
            drive("manual$day", BackupFormat.defaultFileName(LocalDateTime.of(2026, 11, day, 9, 0)))
        }
        assertTrue(DailyBackupPolicy.driveCopiesToDelete(manual).isEmpty())
    }

    @Test
    fun keepsAllWhenThereAreFewerThanSeven() {
        val few = (1..3).map { day -> drive("d$day", BackupFormat.autoFileName(LocalDateTime.of(2026, 12, day, 3, 0))) }
        assertTrue(DailyBackupPolicy.driveCopiesToDelete(few).isEmpty())
    }

    private fun drive(id: String, name: String) = DriveBackup(id, name, sizeBytes = 1L, createdAt = Instant.EPOCH)
}
