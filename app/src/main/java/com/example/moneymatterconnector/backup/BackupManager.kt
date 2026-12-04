package com.example.moneymatterconnector.backup

import androidx.room.withTransaction
import com.example.moneymatterconnector.data.AppDatabase
import com.example.moneymatterconnector.data.Settings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Makes and restores backups of everything the app needs on a new phone: monitored apps, rules and their picks,
 * the saved settings and destination credentials, and optionally the history (transactions, the send queue and
 * captured notifications). Restoring replaces all of it.
 */
@Singleton
class BackupManager @Inject constructor(
    private val db: AppDatabase,
    private val settings: Settings,
) {
    /** The document for the current data. The tables are read in one transaction, so the copy is consistent. */
    suspend fun createDocument(includeHistory: Boolean, now: Long = System.currentTimeMillis()): BackupDocument =
        db.withTransaction {
            val dao = db.backup()
            BackupDocument(
                createdAt = now,
                contents = BackupContents(
                    monitoredApps = dao.apps().map { it.toDto() },
                    appTargets = dao.appTargets().map { it.toDto() },
                    rules = dao.rules().map { it.toDto() },
                    ruleTargets = dao.ruleTargets().map { it.toDto() },
                    settings = settings.backupSettings(),
                    history = if (includeHistory) {
                        HistoryDto(
                            notifications = dao.notifications().map { it.toDto() },
                            transactions = dao.transactions().map { it.toDto() },
                            outbox = dao.outbox().map { it.toDto() },
                        )
                    } else {
                        null
                    },
                ),
            )
        }

    /** The bytes of a backup file. An empty [password] makes a plain file that holds the API keys in readable text. */
    suspend fun export(includeHistory: Boolean, password: String?): ByteArray {
        val document = createDocument(includeHistory)
        return withContext(Dispatchers.Default) { BackupCodec.write(document, password) }
    }

    /** Reads the outer part of a file, so the screen knows whether it needs a password. Throws [BackupException]. */
    fun parse(bytes: ByteArray): ParsedBackup = BackupCodec.parse(bytes)

    /**
     * Decrypts the file if needed, then replaces all rules, apps, settings and history with its contents.
     * Throws [BackupException] before anything is replaced when the file is wrong.
     */
    suspend fun restore(bytes: ByteArray, password: String?) {
        val document = withContext(Dispatchers.Default) { BackupCodec.read(bytes, password) }
        restore(document)
    }

    /**
     * Replaces the data with [document]. Every value is converted first, so a damaged file changes nothing. Settings
     * are written in one commit, then the tables in one transaction. A backup made without history clears the history
     * too, since its rule ids no longer match.
     */
    suspend fun restore(document: BackupDocument) {
        BackupCodec.checkVersion(document.version)
        val contents = document.contents
        val apps = contents.monitoredApps.map { it.toRecord() }
        val appTargets = contents.appTargets.map { it.toRow() }
        val rules = contents.rules.map { it.toRow() }
        val ruleTargets = contents.ruleTargets.map { it.toRow() }
        val history = contents.history
        val notifications = history?.notifications?.map { it.toRow() }.orEmpty()
        val transactions = history?.transactions?.map { it.toRow() }.orEmpty()
        val outbox = history?.outbox?.map { it.toRow() }.orEmpty()

        settings.restoreBackupSettings(contents.settings)
        db.withTransaction {
            val dao = db.backup()
            dao.clearAll()
            dao.insertApps(apps)
            dao.insertAppTargets(appTargets)
            dao.insertRules(rules)
            dao.insertRuleTargets(ruleTargets)
            dao.insertNotifications(notifications)
            dao.insertTransactions(transactions)
            dao.insertOutbox(outbox)
        }
    }
}
