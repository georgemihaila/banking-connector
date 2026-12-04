package com.example.moneymatterconnector.security

import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

/**
 * Turns a PIN into a stored record and checks a PIN against one. The record is "iterations:salt:hash", with a random
 * salt, so the PIN itself is never stored. Slow on purpose: each guess costs [ITERATIONS] rounds of PBKDF2.
 */
object PinHasher {
    const val MIN_LENGTH = 4
    const val MAX_LENGTH = 8
    const val ITERATIONS = 120_000

    private const val SALT_BYTES = 16
    private const val KEY_BITS = 256
    private const val ALGORITHM = "PBKDF2WithHmacSHA256"
    private const val SEPARATOR = ":"

    /** True for 4 to 8 digits. */
    fun isValidPin(pin: String): Boolean = pin.length in MIN_LENGTH..MAX_LENGTH && pin.all { it in '0'..'9' }

    /** A new record for [pin], with a fresh random salt. */
    fun newRecord(pin: String, random: SecureRandom = SecureRandom()): String {
        val salt = ByteArray(SALT_BYTES).also(random::nextBytes)
        val hash = derive(pin, salt, ITERATIONS)
        return listOf(ITERATIONS.toString(), encode(salt), encode(hash)).joinToString(SEPARATOR)
    }

    /** True when [pin] produces the hash in [record]. A malformed record never matches. */
    fun matches(pin: String, record: String): Boolean {
        val parts = record.split(SEPARATOR)
        if (parts.size != 3) return false
        val iterations = parts[0].toIntOrNull()?.takeIf { it > 0 } ?: return false
        val salt = decode(parts[1]) ?: return false
        val expected = decode(parts[2]) ?: return false
        return MessageDigest.isEqual(expected, derive(pin, salt, iterations))
    }

    private fun derive(pin: String, salt: ByteArray, iterations: Int): ByteArray {
        val spec = PBEKeySpec(pin.toCharArray(), salt, iterations, KEY_BITS)
        try {
            return SecretKeyFactory.getInstance(ALGORITHM).generateSecret(spec).encoded
        } finally {
            spec.clearPassword()
        }
    }

    private fun encode(bytes: ByteArray): String = Base64.getEncoder().encodeToString(bytes)

    private fun decode(text: String): ByteArray? = try {
        Base64.getDecoder().decode(text)
    } catch (e: IllegalArgumentException) {
        null
    }
}
