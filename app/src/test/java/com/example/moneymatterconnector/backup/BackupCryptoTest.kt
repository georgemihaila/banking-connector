package com.example.moneymatterconnector.backup

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Base64

class BackupCryptoTest {

    /** The tests use a low work factor so they run fast; the default is checked separately. */
    private val fast = 1_000

    private val plain = "{\"format\":\"${BackupFormat.NAME}\",\"secret\":\"sk-test-123\"}".toByteArray(Charsets.UTF_8)

    @Test
    fun decryptGivesBackTheSameBytes() {
        val file = BackupCrypto.encrypt(plain, "a good password", iterations = fast)

        assertArrayEquals(plain, BackupCrypto.decrypt(file, "a good password"))
    }

    @Test
    fun wrongPasswordIsRefused() {
        val file = BackupCrypto.encrypt(plain, "a good password", iterations = fast)

        val error = assertThrows(BackupException::class.java) { BackupCrypto.decrypt(file, "a wrong password") }
        assertEquals(BackupException.Reason.WRONG_PASSWORD, error.reason)
    }

    @Test
    fun changedCiphertextIsRefusedWithTheSameMessageAsAWrongPassword() {
        val file = BackupCrypto.encrypt(plain, "a good password", iterations = fast)
        val bytes = Base64.getDecoder().decode(file.ciphertext)
        bytes[bytes.size / 2] = (bytes[bytes.size / 2].toInt() xor 0x01).toByte()
        val changed = file.copy(ciphertext = Base64.getEncoder().encodeToString(bytes))

        val error = assertThrows(BackupException::class.java) { BackupCrypto.decrypt(changed, "a good password") }
        assertEquals(BackupException.Reason.WRONG_PASSWORD, error.reason)
    }

    @Test
    fun changedHeaderIsRefusedBecauseItIsBoundToTheTag() {
        // The key does not depend on the format or version fields, so only the additional data can catch this.
        val file = BackupCrypto.encrypt(plain, "a good password", iterations = fast)

        val error = assertThrows(BackupException::class.java) {
            BackupCrypto.decrypt(file.copy(format = "other-format"), "a good password")
        }
        assertEquals(BackupException.Reason.WRONG_PASSWORD, error.reason)
    }

    @Test
    fun envelopeHasTheStandardSizesAndAlgorithm() {
        val file = BackupCrypto.encrypt(plain, "a good password", iterations = fast)

        assertEquals("PBKDF2WithHmacSHA256", file.kdf)
        assertEquals(fast, file.iterations)
        assertTrue(file.encrypted)
        assertEquals(16, Base64.getDecoder().decode(file.salt).size)
        assertEquals(12, Base64.getDecoder().decode(file.iv).size)
        // AES-GCM output is the plain text plus a 128-bit (16 byte) tag.
        assertEquals(plain.size + 16, Base64.getDecoder().decode(file.ciphertext).size)
    }

    @Test
    fun everyEncryptionUsesANewSaltAndIv() {
        val first = BackupCrypto.encrypt(plain, "a good password", iterations = fast)
        val second = BackupCrypto.encrypt(plain, "a good password", iterations = fast)

        assertNotEquals(first.salt, second.salt)
        assertNotEquals(first.iv, second.iv)
        assertNotEquals(first.ciphertext, second.ciphertext)
    }

    @Test
    fun defaultWorkFactorIsAtLeastTheOwaspMinimum() {
        // OWASP's current minimum for PBKDF2-HMAC-SHA256 is 600,000 rounds. Lowering it needs a documented reason.
        assertTrue(BackupCrypto.ITERATIONS >= 600_000)
    }

    @Test
    fun workFactorFromAFileIsCapped() {
        val file = BackupCrypto.encrypt(plain, "a good password", iterations = fast)

        val error = assertThrows(BackupException::class.java) {
            BackupCrypto.decrypt(file.copy(iterations = BackupCrypto.MAX_ITERATIONS + 1), "a good password")
        }
        assertEquals(BackupException.Reason.DAMAGED, error.reason)
    }

    @Test
    fun badBase64IsReportedAsDamaged() {
        val file = BackupCrypto.encrypt(plain, "a good password", iterations = fast)

        val error = assertThrows(BackupException::class.java) {
            BackupCrypto.decrypt(file.copy(salt = "not base64!!"), "a good password")
        }
        assertEquals(BackupException.Reason.DAMAGED, error.reason)
    }
}
