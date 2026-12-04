package com.example.moneymatterconnector.backup

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class BackupCodecTest {

    @Test
    fun plainRoundTripKeepsEveryValue() {
        val document = sampleDocument()
        val bytes = BackupCodec.write(document, password = null)

        val parsed = BackupCodec.parse(bytes)
        assertTrue(parsed is ParsedBackup.Plain)
        assertEquals(document, (parsed as ParsedBackup.Plain).document)
        assertEquals(document, BackupCodec.read(bytes, password = null))
    }

    @Test
    fun roundTripWithoutHistoryKeepsHistoryAbsent() {
        val document = sampleDocument(includeHistory = false)
        val read = BackupCodec.read(BackupCodec.write(document, password = null), password = null)

        assertEquals(null, read.contents.history)
        assertEquals(document, read)
    }

    @Test
    fun plainFileSaysItIsNotEncryptedAndNamesTheFormat() {
        val text = BackupCodec.write(sampleDocument(), password = null).decodeToString()

        assertTrue(text.contains("\"encrypted\": false"))
        assertTrue(text.contains("\"format\": \"${BackupFormat.NAME}\""))
        assertTrue(text.contains("\"version\": ${BackupFormat.VERSION}"))
    }

    @Test
    fun encryptedRoundTripNeedsTheRightPassword() {
        val document = sampleDocument()
        val bytes = BackupCodec.write(document, password = "correct horse battery")

        val parsed = BackupCodec.parse(bytes)
        assertTrue(parsed is ParsedBackup.Encrypted)
        assertEquals(document, BackupCodec.read(bytes, password = "correct horse battery"))

        val wrong = assertThrows(BackupException::class.java) { BackupCodec.read(bytes, password = "wrong password") }
        assertEquals(BackupException.Reason.WRONG_PASSWORD, wrong.reason)
    }

    @Test
    fun encryptedFileWithoutPasswordAsksForOne() {
        val bytes = BackupCodec.write(sampleDocument(), password = "correct horse battery")

        val error = assertThrows(BackupException::class.java) { BackupCodec.read(bytes, password = null) }
        assertEquals(BackupException.Reason.PASSWORD_REQUIRED, error.reason)
    }

    @Test
    fun versionCheckAcceptsTheCurrentVersionAndRefusesNewerOnes() {
        BackupCodec.checkVersion(BackupFormat.VERSION)

        val newer = assertThrows(BackupException::class.java) { BackupCodec.checkVersion(BackupFormat.VERSION + 1) }
        assertEquals(BackupException.Reason.NEWER_VERSION, newer.reason)

        val zero = assertThrows(BackupException::class.java) { BackupCodec.checkVersion(0) }
        assertEquals(BackupException.Reason.DAMAGED, zero.reason)
    }

    @Test
    fun fileFromNewerVersionIsRefusedBeforeItIsRead() {
        val newer = sampleDocument().copy(version = BackupFormat.VERSION + 1)
        val bytes = BackupCodec.write(newer, password = null)

        val error = assertThrows(BackupException::class.java) { BackupCodec.parse(bytes) }
        assertEquals(BackupException.Reason.NEWER_VERSION, error.reason)
    }

    @Test
    fun newerEncryptedFileIsRefusedWithoutAskingForPassword() {
        val bytes = BackupCodec.write(sampleDocument().copy(version = BackupFormat.VERSION + 1), password = "pw-12345678")

        val error = assertThrows(BackupException::class.java) { BackupCodec.parse(bytes) }
        assertEquals(BackupException.Reason.NEWER_VERSION, error.reason)
    }

    @Test
    fun otherFilesAreNotBackups() {
        val notJson = assertThrows(BackupException::class.java) { BackupCodec.parse("hello".toByteArray()) }
        assertEquals(BackupException.Reason.NOT_A_BACKUP, notJson.reason)

        val otherFormat = assertThrows(BackupException::class.java) {
            BackupCodec.parse("""{"format":"something-else","version":1}""".toByteArray())
        }
        assertEquals(BackupException.Reason.NOT_A_BACKUP, otherFormat.reason)

        val noVersion = assertThrows(BackupException::class.java) {
            BackupCodec.parse("""{"format":"${BackupFormat.NAME}"}""".toByteArray())
        }
        assertEquals(BackupException.Reason.NOT_A_BACKUP, noVersion.reason)
    }

    @Test
    fun damagedContentsAreReportedAsDamaged() {
        val text = BackupCodec.write(sampleDocument(), password = null).decodeToString()
        val broken = text.replace("\"EXPENSE\"", "\"NOT_A_TYPE\"")

        val parsed = BackupCodec.parse(broken.toByteArray())
        val error = assertThrows(BackupException::class.java) {
            (parsed as ParsedBackup.Plain).document.contents.rules.single().toRow()
        }
        assertEquals(BackupException.Reason.DAMAGED, error.reason)
    }

    @Test
    fun unknownKeysFromLaterBuildsAreIgnored() {
        val text = BackupCodec.write(sampleDocument(), password = null).decodeToString()
        val withExtra = text.replaceFirst("{", "{\"someFutureField\": {\"a\": 1},")

        assertEquals(sampleDocument(), BackupCodec.read(withExtra.toByteArray(), password = null))
    }
}
