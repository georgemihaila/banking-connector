package com.example.moneymatterconnector.backup

import kotlinx.serialization.Serializable
import java.security.SecureRandom
import java.util.Base64
import javax.crypto.AEADBadTagException
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/**
 * The envelope of an encrypted backup. Every field except [ciphertext] is public. The header fields are also bound
 * to the tag as additional data, so changing one of them makes the file fail to open.
 */
@Serializable
data class EncryptedBackupFile(
    val format: String = BackupFormat.NAME,
    val version: Int = BackupFormat.VERSION,
    val encrypted: Boolean = true,
    val kdf: String = BackupCrypto.KDF,
    val iterations: Int,
    /** 16 random bytes, base64. Made again for every backup. */
    val salt: String,
    /** 12 random bytes, base64. Made again for every encryption. */
    val iv: String,
    /** The encrypted document followed by its 16-byte tag, base64. */
    val ciphertext: String,
)

/**
 * Password encryption for backup files, using only the JDK's standard algorithms: the password becomes a 256-bit key
 * with PBKDF2WithHmacSHA256 (random salt, [ITERATIONS] rounds), and AES-256-GCM encrypts the document with a random
 * 12-byte IV and a 128-bit tag. The password is never stored; nothing is sent anywhere.
 */
object BackupCrypto {
    const val KDF = "PBKDF2WithHmacSHA256"

    /** The work factor for new backups. See docs/backup.md for how it was chosen. */
    const val ITERATIONS = 600_000

    /** The largest work factor accepted from a file, so a crafted file cannot make the app hang. */
    const val MAX_ITERATIONS = 10_000_000

    private const val CIPHER = "AES/GCM/NoPadding"
    private const val KEY_BITS = 256
    private const val SALT_BYTES = 16
    private const val IV_BYTES = 12
    private const val TAG_BITS = 128
    private val random = SecureRandom()

    /**
     * Encrypts [plain] with a key from [password]. [version] is the document's version, so the envelope and the tag
     * agree with it. [iterations] is only lowered by tests.
     */
    fun encrypt(
        plain: ByteArray,
        password: String,
        version: Int = BackupFormat.VERSION,
        iterations: Int = ITERATIONS,
    ): EncryptedBackupFile {
        val salt = ByteArray(SALT_BYTES).also(random::nextBytes)
        val iv = ByteArray(IV_BYTES).also(random::nextBytes)
        val cipher = Cipher.getInstance(CIPHER).apply {
            init(Cipher.ENCRYPT_MODE, deriveKey(password, salt, iterations), GCMParameterSpec(TAG_BITS, iv))
            updateAAD(header(BackupFormat.NAME, version, KDF, iterations))
        }
        return EncryptedBackupFile(
            version = version,
            iterations = iterations,
            salt = encode(salt),
            iv = encode(iv),
            ciphertext = encode(cipher.doFinal(plain)),
        )
    }

    /**
     * Returns the plain bytes. A wrong password and a changed file both throw [BackupException.Reason.WRONG_PASSWORD]:
     * the tag check cannot tell them apart, and the message says so.
     */
    fun decrypt(file: EncryptedBackupFile, password: String): ByteArray {
        if (file.kdf != KDF || file.iterations !in 1..MAX_ITERATIONS) throw damaged()
        val salt = decode(file.salt)
        val iv = decode(file.iv)
        if (salt.size != SALT_BYTES || iv.size != IV_BYTES) throw damaged()
        val ciphertext = decode(file.ciphertext)
        val cipher = Cipher.getInstance(CIPHER).apply {
            init(Cipher.DECRYPT_MODE, deriveKey(password, salt, file.iterations), GCMParameterSpec(TAG_BITS, iv))
            updateAAD(header(file.format, file.version, file.kdf, file.iterations))
        }
        return try {
            cipher.doFinal(ciphertext)
        } catch (e: AEADBadTagException) {
            throw BackupException(BackupException.Reason.WRONG_PASSWORD, e)
        }
    }

    private fun deriveKey(password: String, salt: ByteArray, iterations: Int): SecretKeySpec {
        val spec = PBEKeySpec(password.toCharArray(), salt, iterations, KEY_BITS)
        try {
            val key = SecretKeyFactory.getInstance(KDF).generateSecret(spec).encoded
            return SecretKeySpec(key, "AES")
        } finally {
            spec.clearPassword()
        }
    }

    private fun header(format: String, version: Int, kdf: String, iterations: Int): ByteArray =
        "$format|$version|$kdf|$iterations".toByteArray(Charsets.UTF_8)

    private fun encode(bytes: ByteArray): String = Base64.getEncoder().encodeToString(bytes)

    private fun decode(text: String): ByteArray = try {
        Base64.getDecoder().decode(text)
    } catch (e: IllegalArgumentException) {
        throw damaged(e)
    }

    private fun damaged(cause: Throwable? = null) = BackupException(BackupException.Reason.DAMAGED, cause)
}
