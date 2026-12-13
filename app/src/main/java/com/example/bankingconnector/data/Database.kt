package com.example.bankingconnector.data

import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Index
import androidx.room.Insert
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.RoomDatabase
import androidx.room.Update
import androidx.room.Upsert
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.example.bankingconnector.backup.BackupDao
import com.example.bankingconnector.destination.DestinationType
import kotlinx.coroutines.flow.Flow

/** TRANSFER rules create two linked transactions: an expense from the source and an income into the destination. */
enum class TxType { EXPENSE, INCOME, TRANSFER, IGNORE }
enum class RuleSource { USER, AI }
enum class TxState { PENDING_REVIEW, QUEUED, SENT, REJECTED }
enum class NotifStatus { NEW, IGNORED, UNCLASSIFIED, DUPLICATE, TRANSACTION }

@Entity(tableName = "captured_notification", indices = [Index("postedAt")])
data class CapturedNotification(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val packageName: String,
    val appLabel: String,
    val title: String,
    val text: String,
    val postedAt: Long,
    val status: NotifStatus = NotifStatus.NEW,
    val note: String? = null,
    val ruleId: Long? = null,
    val transactionId: Long? = null,
    /** Where the phone was when the notification arrived, if a location was available. */
    val latitude: Double? = null,
    val longitude: Double? = null,
)

/** A monitored app, as stored. Its account depends on the destination, so that lives in [AppTarget]. */
@Entity(tableName = "monitored_app")
data class MonitoredAppRecord(
    @PrimaryKey val packageName: String,
    val label: String,
    val enabled: Boolean,
)

/** The account one app posts to, for one destination. No row, or a null account, means "use the default account". */
@Entity(tableName = "app_target", primaryKeys = ["packageName", "destination"])
data class AppTarget(
    val packageName: String,
    val destination: DestinationType,
    val accountId: String?,
)

/**
 * A monitored app as the app uses it: the stored fields, plus its account for the active destination.
 * Read with a join (see [MonitoredAppDao]); not stored as a table itself.
 */
data class MonitoredApp(
    val packageName: String,
    val label: String,
    val enabled: Boolean,
    val accountId: String? = null,
) {
    fun toRecord() = MonitoredAppRecord(packageName, label, enabled)
}

@Entity(tableName = "parse_rule", indices = [Index("packageName")])
data class ParseRuleRecord(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val packageName: String,
    /** Java regex with named groups: amount (required), currency, merchant, card, date (optional). */
    val pattern: String,
    val type: TxType,
    val source: RuleSource,
    /** Trusted rules send automatically; untrusted (new AI) rules wait for review. */
    val trusted: Boolean,
    val enabled: Boolean = true,
    val hitCount: Int = 0,
    val createdAt: Long,
)

/**
 * The account, category and transfer destination of one rule for one destination. Each destination keeps its own
 * picks, so switching destinations keeps both sets.
 */
@Entity(tableName = "rule_target", primaryKeys = ["ruleId", "destination"])
data class RuleTarget(
    val ruleId: Long,
    val destination: DestinationType,
    val accountId: String?,
    val categoryId: String?,
    /** Destination account for TRANSFER rules. */
    val transferAccountId: String?,
)

/**
 * A parse rule as the app uses it: the stored fields, plus its picks for the active destination.
 * Read with a join (see [RuleDao]); not stored as a table itself. Write it back with [toRecord] and a [RuleTarget].
 */
data class ParseRule(
    val id: Long = 0,
    val packageName: String,
    /** Java regex with named groups: amount (required), currency, merchant, card, date (optional). */
    val pattern: String,
    val type: TxType,
    val categoryId: String?,
    val source: RuleSource,
    /** Trusted rules send automatically; untrusted (new AI) rules wait for review. */
    val trusted: Boolean,
    val enabled: Boolean = true,
    val hitCount: Int = 0,
    val createdAt: Long,
    /** Account override for this rule. Null uses the app's account, then the default account. */
    val accountId: String? = null,
    /** Destination account for TRANSFER rules. */
    val transferAccountId: String? = null,
) {
    fun toRecord() = ParseRuleRecord(
        id = id,
        packageName = packageName,
        pattern = pattern,
        type = type,
        source = source,
        trusted = trusted,
        enabled = enabled,
        hitCount = hitCount,
        createdAt = createdAt,
    )

    fun toTarget(destination: DestinationType) = RuleTarget(
        ruleId = id,
        destination = destination,
        accountId = accountId,
        categoryId = categoryId,
        transferAccountId = transferAccountId,
    )

    companion object {
        /** A rule written by Claude or saved from an example. [trusted] rules send without review. */
        fun ai(
            packageName: String,
            pattern: String,
            type: TxType,
            categoryId: String?,
            trusted: Boolean,
            accountId: String? = null,
            transferAccountId: String? = null,
        ) = ParseRule(
            packageName = packageName,
            pattern = pattern,
            type = type,
            categoryId = categoryId,
            source = RuleSource.AI,
            trusted = trusted,
            accountId = accountId,
            transferAccountId = transferAccountId,
            createdAt = System.currentTimeMillis(),
        )

        /**
         * A rule Claude wrote while reading a notification. That notification already matched it, so the rule
         * starts at one hit. Rules saved by hand or from the editor's example keep the [ai] count of zero.
         */
        fun fromNotification(
            packageName: String,
            pattern: String,
            type: TxType,
            categoryId: String?,
            trusted: Boolean,
        ): ParseRule = ai(packageName, pattern, type, categoryId, trusted).copy(hitCount = 1)
    }
}

@Entity(tableName = "transaction_record", indices = [Index("occurredAt")])
data class TransactionRecord(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val notificationId: Long?,
    val ruleId: Long?,
    val type: TxType,
    val amountMinor: Long,
    val currency: String,
    val merchant: String?,
    val cardLast4: String?,
    val occurredAt: Long,
    val categoryId: String?,
    val accountId: String?,
    val state: TxState,
    val createdAt: Long,
    val sentAt: Long? = null,
    /** For the two legs of a transfer: the id of the other leg. */
    val pairId: Long? = null,
    /** The destination this transaction was queued for. It is sent there, even after the active destination changes. */
    @ColumnInfo(defaultValue = "'MONEYMATTER'")
    val destination: DestinationType = DestinationType.MONEYMATTER,
    /** The id the destination gave the transaction when it was sent. */
    val remoteId: String? = null,
)

/** Send queue. A row exists while a transaction is waiting to be sent to MoneyMatter. */
@Entity(tableName = "outbox")
data class OutboxItem(
    @PrimaryKey val transactionId: Long,
    val attempts: Int = 0,
    val lastError: String? = null,
    val nextAttemptAt: Long = 0,
)

@Dao
interface NotificationDao {
    @Insert
    suspend fun insert(n: CapturedNotification): Long

    @Query("SELECT * FROM captured_notification WHERE id = :id")
    suspend fun get(id: Long): CapturedNotification?

    /** The newest [limit] notifications, most recent first. The list grows a page at a time. */
    @Query("SELECT * FROM captured_notification ORDER BY postedAt DESC LIMIT :limit")
    fun recent(limit: Int): Flow<List<CapturedNotification>>

    /** Notifications with [status] that produced no transaction, most recent first. */
    @Query("SELECT * FROM captured_notification WHERE status = :status AND transactionId IS NULL ORDER BY postedAt DESC")
    fun unlinked(status: NotifStatus): Flow<List<CapturedNotification>>

    /** How many notifications are newer than [id], so a page that reaches it can be loaded. */
    @Query("SELECT COUNT(*) FROM captured_notification WHERE postedAt > (SELECT postedAt FROM captured_notification WHERE id = :id)")
    suspend fun newerThan(id: Long): Int

    @Query("UPDATE captured_notification SET status = :status, note = :note, ruleId = :ruleId, transactionId = :txId WHERE id = :id")
    suspend fun setResult(id: Long, status: NotifStatus, note: String?, ruleId: Long?, txId: Long?)

    @Query("UPDATE captured_notification SET transactionId = NULL WHERE transactionId IN (:txIds)")
    suspend fun clearTransactionLinks(txIds: List<Long>)

    @Query("DELETE FROM captured_notification WHERE id IN (:ids)")
    suspend fun deleteRecords(ids: List<Long>)

    @Query("UPDATE captured_notification SET latitude = :latitude, longitude = :longitude WHERE id = :id")
    suspend fun setLocation(id: Long, latitude: Double, longitude: Double)
}

/** Joins a rule with its picks for one destination. Append a WHERE or ORDER BY clause. */
private const val RULE_SELECT = "SELECT p.id, p.packageName, p.pattern, p.type, p.source, p.trusted, p.enabled, " +
    "p.hitCount, p.createdAt, t.categoryId, t.accountId, t.transferAccountId " +
    "FROM parse_rule p LEFT JOIN rule_target t ON t.ruleId = p.id AND t.destination = :destination"

@Dao
interface RuleDao {
    @Insert
    suspend fun insertRecord(rule: ParseRuleRecord): Long

    @Update
    suspend fun updateRecord(rule: ParseRuleRecord)

    @Upsert
    suspend fun upsertTarget(target: RuleTarget)

    @Query(RULE_SELECT + " WHERE p.id = :id")
    suspend fun get(id: Long, destination: DestinationType): ParseRule?

    @Query(RULE_SELECT + " WHERE p.packageName = :pkg AND p.enabled = 1 ORDER BY p.id")
    suspend fun enabledFor(pkg: String, destination: DestinationType): List<ParseRule>

    /** The patterns of every rule for [pkg], enabled or not. Used to skip rules that already exist. */
    @Query("SELECT pattern FROM parse_rule WHERE packageName = :pkg")
    suspend fun patternsFor(pkg: String): List<String>

    @Query(RULE_SELECT + " ORDER BY p.packageName, p.id")
    fun all(destination: DestinationType): Flow<List<ParseRule>>

    @Query("UPDATE parse_rule SET trusted = 1 WHERE id = :id")
    suspend fun trust(id: Long)

    @Query("UPDATE parse_rule SET enabled = :enabled WHERE id = :id")
    suspend fun setEnabled(id: Long, enabled: Boolean)

    @Query("UPDATE parse_rule SET trusted = :trusted WHERE id = :id")
    suspend fun setTrusted(id: Long, trusted: Boolean)

    @Query("UPDATE parse_rule SET hitCount = hitCount + 1 WHERE id = :id")
    suspend fun hit(id: Long)

    @Query("UPDATE parse_rule SET enabled = :enabled WHERE id IN (:ids)")
    suspend fun setEnabledIn(ids: List<Long>, enabled: Boolean)

    /** Removes the stored rules only. Use [deleteRules] to remove their picks too. */
    @Query("DELETE FROM parse_rule WHERE id IN (:ids)")
    suspend fun deleteRecords(ids: List<Long>)

    @Query("DELETE FROM rule_target WHERE ruleId IN (:ids)")
    suspend fun deleteTargets(ids: List<Long>)
}

/** Deletes rules together with their picks for every destination. */
suspend fun RuleDao.deleteRules(ids: List<Long>) {
    if (ids.isEmpty()) return
    deleteTargets(ids)
    deleteRecords(ids)
}

/** Stores a new rule and its picks for [destination]. Returns the new rule id. */
suspend fun RuleDao.insertRule(rule: ParseRule, destination: DestinationType): Long {
    val id = insertRecord(rule.toRecord())
    upsertTarget(rule.copy(id = id).toTarget(destination))
    return id
}

/** Saves an edited rule and its picks for [destination]. */
suspend fun RuleDao.saveRule(rule: ParseRule, destination: DestinationType) {
    updateRecord(rule.toRecord())
    upsertTarget(rule.toTarget(destination))
}

@Dao
interface MonitoredAppDao {
    @Upsert
    suspend fun upsertRecord(app: MonitoredAppRecord)

    @Upsert
    suspend fun upsertTarget(target: AppTarget)

    @Query(APP_SELECT + " WHERE a.packageName = :pkg")
    suspend fun get(pkg: String, destination: DestinationType): MonitoredApp?

    @Query(APP_SELECT + " ORDER BY a.label")
    fun all(destination: DestinationType): Flow<List<MonitoredApp>>

    @Query("DELETE FROM app_target WHERE packageName = :pkg")
    suspend fun deleteTargets(pkg: String)

    @Query("DELETE FROM monitored_app WHERE packageName = :pkg")
    suspend fun deleteRecord(pkg: String)
}

/** Joins a monitored app with its account for one destination. Append a WHERE or ORDER BY clause. */
private const val APP_SELECT = "SELECT a.packageName, a.label, a.enabled, t.accountId " +
    "FROM monitored_app a LEFT JOIN app_target t ON t.packageName = a.packageName AND t.destination = :destination"

/** Removes an app from monitoring, with its account picks. */
suspend fun MonitoredAppDao.deleteApp(pkg: String) {
    deleteTargets(pkg)
    deleteRecord(pkg)
}

/** Stores an app's fields and its account for [destination]. */
suspend fun MonitoredAppDao.saveApp(app: MonitoredApp, destination: DestinationType) {
    upsertRecord(app.toRecord())
    upsertTarget(AppTarget(app.packageName, destination, app.accountId))
}

@Dao
interface TransactionDao {
    @Insert
    suspend fun insert(t: TransactionRecord): Long

    @Query("SELECT * FROM transaction_record WHERE id = :id")
    suspend fun get(id: Long): TransactionRecord?

    @Query("SELECT * FROM transaction_record WHERE state = :state ORDER BY occurredAt DESC")
    fun byState(state: TxState): Flow<List<TransactionRecord>>

    /** The newest [limit] transactions sent to MoneyMatter, most recently sent first. */
    @Query("SELECT * FROM transaction_record WHERE state = 'SENT' ORDER BY COALESCE(sentAt, occurredAt) DESC LIMIT :limit")
    fun sent(limit: Int): Flow<List<TransactionRecord>>

    @Query("SELECT COUNT(*) FROM transaction_record WHERE state = 'SENT'")
    fun sentCount(): Flow<Int>

    /** How many sent transactions were sent after [id], so a page that reaches it can be loaded. */
    @Query(
        "SELECT COUNT(*) FROM transaction_record WHERE state = 'SENT' AND COALESCE(sentAt, occurredAt) > " +
            "(SELECT COALESCE(sentAt, occurredAt) FROM transaction_record WHERE id = :id AND state = 'SENT')"
    )
    suspend fun sentNewerThan(id: Long): Int

    /** The transactions with these ids, and the other legs of any transfer among them. */
    @Query(
        "SELECT * FROM transaction_record WHERE id IN (:ids) " +
            "OR id IN (SELECT pairId FROM transaction_record WHERE id IN (:ids) AND pairId IS NOT NULL)"
    )
    fun byIds(ids: List<Long>): Flow<List<TransactionRecord>>

    @Query("UPDATE transaction_record SET categoryId = :categoryId WHERE id = :id")
    suspend fun setCategory(id: Long, categoryId: String?)

    /**
     * Non-rejected transactions for [destination] with the same amount and currency in a time window
     * (for duplicate detection).
     */
    @Query(
        "SELECT * FROM transaction_record WHERE amountMinor = :amountMinor AND currency = :currency " +
            "AND state != 'REJECTED' AND destination = :destination AND occurredAt BETWEEN :from AND :to"
    )
    suspend fun similar(
        amountMinor: Long,
        currency: String,
        from: Long,
        to: Long,
        destination: DestinationType,
    ): List<TransactionRecord>

    @Query("DELETE FROM transaction_record WHERE id IN (:ids)")
    suspend fun deleteRecords(ids: List<Long>)

    @Query("UPDATE transaction_record SET state = :state, sentAt = :sentAt WHERE id = :id")
    suspend fun setState(id: Long, state: TxState, sentAt: Long?)

    @Query("UPDATE transaction_record SET state = 'SENT', sentAt = :sentAt, remoteId = :remoteId WHERE id = :id")
    suspend fun markSent(id: Long, sentAt: Long, remoteId: String?)

    @Query("UPDATE transaction_record SET merchant = :merchant WHERE id = :id")
    suspend fun setMerchant(id: Long, merchant: String)

    @Query("UPDATE transaction_record SET pairId = :pairId WHERE id = :id")
    suspend fun setPair(id: Long, pairId: Long?)
}

@Dao
interface OutboxDao {
    @Upsert
    suspend fun upsert(item: OutboxItem)

    @Query("SELECT * FROM outbox WHERE nextAttemptAt <= :now")
    suspend fun due(now: Long): List<OutboxItem>

    @Query("SELECT COUNT(*) FROM outbox")
    fun count(): Flow<Int>

    @Query("SELECT * FROM outbox")
    fun all(): Flow<List<OutboxItem>>

    @Query("DELETE FROM outbox WHERE transactionId IN (:txIds)")
    suspend fun deleteFor(txIds: List<Long>)

    @Query("DELETE FROM outbox WHERE transactionId = :txId")
    suspend fun delete(txId: Long)

    @Query("UPDATE outbox SET nextAttemptAt = 0")
    suspend fun makeAllDue()
}

/** Why Claude was called: to read a notification, or to draft a rule from one. */
enum class ClaudePurpose { CLASSIFY, DRAFT }

/**
 * One Claude call that Claude answered, with the tokens it used. It holds no notification text, and backups do not
 * include it: it is this phone's own count.
 */
@Entity(tableName = "claude_usage", indices = [Index("at")])
data class ClaudeUsage(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val at: Long,
    val purpose: ClaudePurpose,
    val model: String,
    val inputTokens: Int,
    val outputTokens: Int,
)

/** Calls and tokens for one model over a period. */
data class ModelUsageTotal(
    val model: String,
    val calls: Int,
    val inputTokens: Long,
    val outputTokens: Long,
)

@Dao
interface ClaudeUsageDao {
    @Insert
    suspend fun insert(row: ClaudeUsage)

    /** Totals per model for calls made at or after [since] (epoch millis). Re-emits when a call is added. */
    @Query(
        "SELECT model, COUNT(*) AS calls, SUM(inputTokens) AS inputTokens, SUM(outputTokens) AS outputTokens " +
            "FROM claude_usage WHERE at >= :since GROUP BY model ORDER BY model"
    )
    fun totalsSince(since: Long): Flow<List<ModelUsageTotal>>

    @Query("DELETE FROM claude_usage")
    suspend fun clear()
}

@Database(
    entities = [
        CapturedNotification::class,
        MonitoredAppRecord::class,
        AppTarget::class,
        ParseRuleRecord::class,
        RuleTarget::class,
        TransactionRecord::class,
        OutboxItem::class,
        ClaudeUsage::class,
    ],
    version = 6,
    exportSchema = true,
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun notifications(): NotificationDao
    abstract fun apps(): MonitoredAppDao
    abstract fun rules(): RuleDao
    abstract fun transactions(): TransactionDao
    abstract fun outbox(): OutboxDao
    abstract fun claudeUsage(): ClaudeUsageDao
    abstract fun backup(): BackupDao
}

/** Builds a migration that runs each statement in [sql], in order. Existing data is kept. */
private fun migration(from: Int, vararg sql: String) = object : Migration(from, from + 1) {
    override fun migrate(db: SupportSQLiteDatabase) {
        sql.forEach { db.execSQL(it) }
    }
}

/** Adds the per-rule account column. */
val MIGRATION_1_2 = migration(1, "ALTER TABLE parse_rule ADD COLUMN accountId TEXT")

/** Adds transfer destination on rules and the link between the two legs of a transfer. */
val MIGRATION_2_3 = migration(
    2,
    "ALTER TABLE parse_rule ADD COLUMN transferAccountId TEXT",
    "ALTER TABLE transaction_record ADD COLUMN pairId INTEGER",
)

/** Adds the location where each notification arrived. */
val MIGRATION_3_4 = migration(
    3,
    "ALTER TABLE captured_notification ADD COLUMN latitude REAL",
    "ALTER TABLE captured_notification ADD COLUMN longitude REAL",
)

/**
 * Destinations: each destination keeps its own account and category picks for rules and apps, and each queued
 * transaction records the destination it was queued for. Existing picks become the MoneyMatter destination's.
 * The old columns are removed by rebuilding the table, not with DROP COLUMN, so older Android versions still work.
 */
val MIGRATION_4_5 = object : Migration(4, 5) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `rule_target` (`ruleId` INTEGER NOT NULL, `destination` TEXT NOT NULL, " +
                "`accountId` TEXT, `categoryId` TEXT, `transferAccountId` TEXT, PRIMARY KEY(`ruleId`, `destination`))"
        )
        db.execSQL(
            "INSERT INTO rule_target (ruleId, destination, accountId, categoryId, transferAccountId) " +
                "SELECT id, 'MONEYMATTER', accountId, categoryId, transferAccountId FROM parse_rule"
        )
        db.execSQL(
            "CREATE TABLE `parse_rule_new` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                "`packageName` TEXT NOT NULL, `pattern` TEXT NOT NULL, `type` TEXT NOT NULL, " +
                "`source` TEXT NOT NULL, `trusted` INTEGER NOT NULL, `enabled` INTEGER NOT NULL, " +
                "`hitCount` INTEGER NOT NULL, `createdAt` INTEGER NOT NULL)"
        )
        db.execSQL(
            "INSERT INTO parse_rule_new (id, packageName, pattern, type, source, trusted, enabled, hitCount, createdAt) " +
                "SELECT id, packageName, pattern, type, source, trusted, enabled, hitCount, createdAt FROM parse_rule"
        )
        db.execSQL("DROP TABLE parse_rule")
        db.execSQL("ALTER TABLE parse_rule_new RENAME TO parse_rule")
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_parse_rule_packageName` ON `parse_rule` (`packageName`)")

        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `app_target` (`packageName` TEXT NOT NULL, `destination` TEXT NOT NULL, " +
                "`accountId` TEXT, PRIMARY KEY(`packageName`, `destination`))"
        )
        db.execSQL(
            "INSERT INTO app_target (packageName, destination, accountId) " +
                "SELECT packageName, 'MONEYMATTER', accountId FROM monitored_app"
        )
        db.execSQL(
            "CREATE TABLE `monitored_app_new` (`packageName` TEXT NOT NULL, `label` TEXT NOT NULL, " +
                "`enabled` INTEGER NOT NULL, PRIMARY KEY(`packageName`))"
        )
        db.execSQL("INSERT INTO monitored_app_new (packageName, label, enabled) SELECT packageName, label, enabled FROM monitored_app")
        db.execSQL("DROP TABLE monitored_app")
        db.execSQL("ALTER TABLE monitored_app_new RENAME TO monitored_app")

        db.execSQL("ALTER TABLE transaction_record ADD COLUMN destination TEXT NOT NULL DEFAULT 'MONEYMATTER'")
        db.execSQL("ALTER TABLE transaction_record ADD COLUMN remoteId TEXT")
    }
}

/** Adds the count of Claude calls and the tokens each used. Existing data is kept. */
val MIGRATION_5_6 = migration(
    5,
    "CREATE TABLE IF NOT EXISTS `claude_usage` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
        "`at` INTEGER NOT NULL, `purpose` TEXT NOT NULL, `model` TEXT NOT NULL, " +
        "`inputTokens` INTEGER NOT NULL, `outputTokens` INTEGER NOT NULL)",
    "CREATE INDEX IF NOT EXISTS `index_claude_usage_at` ON `claude_usage` (`at`)",
)
