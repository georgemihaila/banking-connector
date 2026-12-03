package com.example.moneymatterconnector.data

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

@Entity(tableName = "monitored_app")
data class MonitoredApp(
    @PrimaryKey val packageName: String,
    val label: String,
    val enabled: Boolean,
    val accountId: String? = null,
)

@Entity(tableName = "parse_rule", indices = [Index("packageName")])
data class ParseRule(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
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

    @Query("SELECT * FROM captured_notification ORDER BY postedAt DESC LIMIT 100")
    fun recent(): Flow<List<CapturedNotification>>

    @Query("UPDATE captured_notification SET status = :status, note = :note, ruleId = :ruleId, transactionId = :txId WHERE id = :id")
    suspend fun setResult(id: Long, status: NotifStatus, note: String?, ruleId: Long?, txId: Long?)

    @Query("UPDATE captured_notification SET latitude = :latitude, longitude = :longitude WHERE id = :id")
    suspend fun setLocation(id: Long, latitude: Double, longitude: Double)
}

@Dao
interface RuleDao {
    @Insert
    suspend fun insert(rule: ParseRule): Long

    @Query("SELECT * FROM parse_rule WHERE id = :id")
    suspend fun get(id: Long): ParseRule?

    @Query("SELECT * FROM parse_rule WHERE packageName = :pkg AND enabled = 1 ORDER BY id")
    suspend fun enabledFor(pkg: String): List<ParseRule>

    @Query("SELECT * FROM parse_rule ORDER BY packageName, id")
    fun all(): Flow<List<ParseRule>>

    @Query("UPDATE parse_rule SET trusted = 1 WHERE id = :id")
    suspend fun trust(id: Long)

    @Query("UPDATE parse_rule SET enabled = :enabled WHERE id = :id")
    suspend fun setEnabled(id: Long, enabled: Boolean)

    @Query("UPDATE parse_rule SET hitCount = hitCount + 1 WHERE id = :id")
    suspend fun hit(id: Long)

    @Update
    suspend fun update(rule: ParseRule)

    @Query("DELETE FROM parse_rule WHERE id = :id")
    suspend fun delete(id: Long)

    @Query("UPDATE parse_rule SET enabled = :enabled WHERE id IN (:ids)")
    suspend fun setEnabledIn(ids: List<Long>, enabled: Boolean)

    @Query("DELETE FROM parse_rule WHERE id IN (:ids)")
    suspend fun deleteIn(ids: List<Long>)
}

@Dao
interface MonitoredAppDao {
    @Upsert
    suspend fun upsert(app: MonitoredApp)

    @Query("SELECT * FROM monitored_app WHERE packageName = :pkg")
    suspend fun get(pkg: String): MonitoredApp?

    @Query("SELECT * FROM monitored_app ORDER BY label")
    fun all(): Flow<List<MonitoredApp>>

    @Query("DELETE FROM monitored_app WHERE packageName = :pkg")
    suspend fun delete(pkg: String)
}

@Dao
interface TransactionDao {
    @Insert
    suspend fun insert(t: TransactionRecord): Long

    @Query("SELECT * FROM transaction_record WHERE id = :id")
    suspend fun get(id: Long): TransactionRecord?

    @Query("SELECT * FROM transaction_record WHERE state = :state ORDER BY occurredAt DESC")
    fun byState(state: TxState): Flow<List<TransactionRecord>>

    /** Transactions already sent to MoneyMatter, most recently sent first. */
    @Query("SELECT * FROM transaction_record WHERE state = 'SENT' ORDER BY COALESCE(sentAt, occurredAt) DESC")
    fun sent(): Flow<List<TransactionRecord>>

    @Query("SELECT * FROM transaction_record")
    fun all(): Flow<List<TransactionRecord>>

    @Query("UPDATE transaction_record SET categoryId = :categoryId WHERE id = :id")
    suspend fun setCategory(id: Long, categoryId: String?)

    /** Non-rejected transactions with the same amount and currency in a time window (for duplicate detection). */
    @Query(
        "SELECT * FROM transaction_record WHERE amountMinor = :amountMinor AND currency = :currency " +
            "AND state != 'REJECTED' AND occurredAt BETWEEN :from AND :to"
    )
    suspend fun similar(amountMinor: Long, currency: String, from: Long, to: Long): List<TransactionRecord>

    @Query("UPDATE transaction_record SET state = :state, sentAt = :sentAt WHERE id = :id")
    suspend fun setState(id: Long, state: TxState, sentAt: Long?)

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

    @Query("DELETE FROM outbox WHERE transactionId = :txId")
    suspend fun delete(txId: Long)

    @Query("UPDATE outbox SET nextAttemptAt = 0")
    suspend fun makeAllDue()
}

@Database(
    entities = [
        CapturedNotification::class,
        MonitoredApp::class,
        ParseRule::class,
        TransactionRecord::class,
        OutboxItem::class,
    ],
    version = 4,
    exportSchema = true,
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun notifications(): NotificationDao
    abstract fun apps(): MonitoredAppDao
    abstract fun rules(): RuleDao
    abstract fun transactions(): TransactionDao
    abstract fun outbox(): OutboxDao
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
