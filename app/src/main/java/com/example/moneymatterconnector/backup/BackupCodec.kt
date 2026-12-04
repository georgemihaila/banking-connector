package com.example.moneymatterconnector.backup

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull

/** A backup file as read. An encrypted one needs its password before the document can be read. */
sealed interface ParsedBackup {
    class Plain(val document: BackupDocument) : ParsedBackup
    class Encrypted(val file: EncryptedBackupFile) : ParsedBackup
}

/**
 * Reads and writes backup files. A plain file is the document as JSON with `"encrypted": false`. An encrypted file
 * is the envelope from [BackupCrypto], whose ciphertext holds that same document JSON.
 */
object BackupCodec {
    /** Defaults are written, so `"encrypted": false` is always in a plain file. Unknown keys are ignored when reading. */
    private val json = Json {
        encodeDefaults = true
        prettyPrint = true
        ignoreUnknownKeys = true
    }

    /** The bytes of a backup file. An empty [password] makes a plain file. */
    fun write(document: BackupDocument, password: String?): ByteArray =
        if (password.isNullOrEmpty()) {
            json.encodeToString(BackupDocument.serializer(), document.copy(encrypted = false)).toByteArray(Charsets.UTF_8)
        } else {
            val plain = write(document, password = null)
            val envelope = BackupCrypto.encrypt(plain, password, version = document.version)
            json.encodeToString(EncryptedBackupFile.serializer(), envelope).toByteArray(Charsets.UTF_8)
        }

    /**
     * Reads the outer part of a file and checks that it is a backup of a version this app can restore. Nothing
     * inside an encrypted file is read here.
     */
    fun parse(bytes: ByteArray): ParsedBackup {
        val root = readObject(bytes)
        if (root.text("format") != BackupFormat.NAME) throw BackupException(BackupException.Reason.NOT_A_BACKUP)
        val version = (root["version"] as? JsonPrimitive)?.intOrNull
            ?: throw BackupException(BackupException.Reason.NOT_A_BACKUP)
        checkVersion(version)

        return try {
            if ((root["encrypted"] as? JsonPrimitive)?.booleanOrNull == true) {
                ParsedBackup.Encrypted(json.decodeFromJsonElement(EncryptedBackupFile.serializer(), root))
            } else {
                ParsedBackup.Plain(json.decodeFromJsonElement(BackupDocument.serializer(), root))
            }
        } catch (e: IllegalArgumentException) {
            throw BackupException(BackupException.Reason.DAMAGED, e)
        }
    }

    /** The document of a file. Encrypted files need [password]. Throws [BackupException] for anything wrong with the file. */
    fun read(bytes: ByteArray, password: String?): BackupDocument = when (val parsed = parse(bytes)) {
        is ParsedBackup.Plain -> parsed.document
        is ParsedBackup.Encrypted -> {
            if (password.isNullOrEmpty()) throw BackupException(BackupException.Reason.PASSWORD_REQUIRED)
            val plain = BackupCrypto.decrypt(parsed.file, password)
            val document = try {
                json.decodeFromString(BackupDocument.serializer(), plain.decodeToString())
            } catch (e: IllegalArgumentException) {
                throw BackupException(BackupException.Reason.DAMAGED, e)
            }
            if (document.format != BackupFormat.NAME) throw BackupException(BackupException.Reason.NOT_A_BACKUP)
            checkVersion(document.version)
            document
        }
    }

    /**
     * Accepts versions 1 up to [BackupFormat.VERSION]. A newer file is refused with its own reason, so the message can
     * ask for an update. Zero or negative versions cannot come from this app.
     */
    fun checkVersion(version: Int) {
        if (version > BackupFormat.VERSION) throw BackupException(BackupException.Reason.NEWER_VERSION)
        if (version < 1) throw BackupException(BackupException.Reason.DAMAGED)
    }

    /** The file as a JSON object. Anything else, including text that is not JSON, is not a backup. */
    private fun readObject(bytes: ByteArray): JsonObject {
        val element = try {
            json.parseToJsonElement(bytes.decodeToString())
        } catch (e: IllegalArgumentException) {
            throw BackupException(BackupException.Reason.NOT_A_BACKUP, e)
        }
        return element as? JsonObject ?: throw BackupException(BackupException.Reason.NOT_A_BACKUP)
    }

    private fun JsonObject.text(key: String): String? = (this[key] as? JsonPrimitive)?.contentOrNull
}
