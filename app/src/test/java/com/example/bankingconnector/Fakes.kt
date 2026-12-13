package com.example.bankingconnector

import com.example.bankingconnector.data.CapturedNotification
import com.example.bankingconnector.data.NotifStatus
import com.example.bankingconnector.data.NotificationDao
import com.example.bankingconnector.data.OutboxDao
import com.example.bankingconnector.data.OutboxItem
import com.example.bankingconnector.data.ParseRule
import com.example.bankingconnector.data.ParseRuleRecord
import com.example.bankingconnector.data.RuleDao
import com.example.bankingconnector.data.RuleTarget
import com.example.bankingconnector.data.TransactionDao
import com.example.bankingconnector.data.TransactionRecord
import com.example.bankingconnector.data.TxState
import com.example.bankingconnector.destination.Capabilities
import com.example.bankingconnector.destination.Catalog
import com.example.bankingconnector.destination.ConfigField
import com.example.bankingconnector.destination.Destination
import com.example.bankingconnector.destination.DestinationMemo
import com.example.bankingconnector.destination.DestinationProvider
import com.example.bankingconnector.destination.DestinationSettings
import com.example.bankingconnector.destination.DestinationType
import com.example.bankingconnector.destination.OutgoingTransaction
import com.example.bankingconnector.pipeline.NotificationHandler
import com.example.bankingconnector.work.SendScheduler
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flowOf

/** In-memory stand-ins for the Room DAOs. They keep rows in a map; only the members the tests use do real work. */
class FakeTransactionDao : TransactionDao {
    val rows = linkedMapOf<Long, TransactionRecord>()
    override suspend fun deleteRecords(ids: List<Long>) {
        ids.forEach { rows.remove(it) }
    }
    private var nextId = 1L

    override suspend fun insert(t: TransactionRecord): Long {
        val id = nextId++
        rows[id] = t.copy(id = id)
        return id
    }

    override suspend fun get(id: Long): TransactionRecord? = rows[id]

    override fun byState(state: TxState): Flow<List<TransactionRecord>> = flowOf(rows.values.filter { it.state == state })

    override fun sent(limit: Int): Flow<List<TransactionRecord>> =
        flowOf(rows.values.filter { it.state == TxState.SENT }.take(limit))

    override fun sentCount(): Flow<Int> = flowOf(rows.values.count { it.state == TxState.SENT })

    override suspend fun sentNewerThan(id: Long): Int = 0

    override fun byIds(ids: List<Long>): Flow<List<TransactionRecord>> =
        flowOf(rows.values.filter { it.id in ids })

    override suspend fun setCategory(id: Long, categoryId: String?) {
        rows[id]?.let { rows[id] = it.copy(categoryId = categoryId) }
    }

    override suspend fun similar(
        amountMinor: Long,
        currency: String,
        from: Long,
        to: Long,
        destination: DestinationType,
    ): List<TransactionRecord> =
        rows.values.filter {
            it.amountMinor == amountMinor && it.currency == currency && it.state != TxState.REJECTED &&
                it.destination == destination && it.occurredAt in from..to
        }

    override suspend fun setState(id: Long, state: TxState, sentAt: Long?) {
        rows[id]?.let { rows[id] = it.copy(state = state, sentAt = sentAt) }
    }

    override suspend fun markSent(id: Long, sentAt: Long, remoteId: String?) {
        rows[id]?.let { rows[id] = it.copy(state = TxState.SENT, sentAt = sentAt, remoteId = remoteId) }
    }

    override suspend fun setMerchant(id: Long, merchant: String) {
        rows[id]?.let { rows[id] = it.copy(merchant = merchant) }
    }

    override suspend fun setPair(id: Long, pairId: Long?) {
        rows[id]?.let { rows[id] = it.copy(pairId = pairId) }
    }
}

/** Rules as two maps, like the two tables: the rule rows, and the picks per destination. */
class FakeRuleDao : RuleDao {
    val records = linkedMapOf<Long, ParseRuleRecord>()
    val targets = linkedMapOf<Pair<Long, DestinationType>, RuleTarget>()
    val trusted = mutableSetOf<Long>()
    private var nextId = 1L

    override suspend fun insertRecord(rule: ParseRuleRecord): Long {
        val id = nextId++
        records[id] = rule.copy(id = id)
        return id
    }

    override suspend fun updateRecord(rule: ParseRuleRecord) {
        records[rule.id] = rule
    }

    override suspend fun upsertTarget(target: RuleTarget) {
        targets[target.ruleId to target.destination] = target
    }

    /** The rule joined with its picks for [destination], as the real query does. */
    private fun joined(record: ParseRuleRecord, destination: DestinationType): ParseRule {
        val target = targets[record.id to destination]
        return ParseRule(
            id = record.id,
            packageName = record.packageName,
            pattern = record.pattern,
            type = record.type,
            categoryId = target?.categoryId,
            source = record.source,
            trusted = record.trusted,
            enabled = record.enabled,
            hitCount = record.hitCount,
            createdAt = record.createdAt,
            accountId = target?.accountId,
            transferAccountId = target?.transferAccountId,
        )
    }

    override suspend fun get(id: Long, destination: DestinationType): ParseRule? =
        records[id]?.let { joined(it, destination) }

    override suspend fun enabledFor(pkg: String, destination: DestinationType): List<ParseRule> =
        records.values.filter { it.packageName == pkg && it.enabled }.map { joined(it, destination) }

    override suspend fun patternsFor(pkg: String): List<String> =
        records.values.filter { it.packageName == pkg }.map { it.pattern }

    override fun all(destination: DestinationType): Flow<List<ParseRule>> =
        flowOf(records.values.map { joined(it, destination) })

    override suspend fun trust(id: Long) {
        trusted += id
    }

    override suspend fun setEnabled(id: Long, enabled: Boolean) {
        records[id]?.let { records[id] = it.copy(enabled = enabled) }
    }

    override suspend fun setTrusted(id: Long, trusted: Boolean) {
        records[id]?.let { records[id] = it.copy(trusted = trusted) }
    }

    override suspend fun hit(id: Long) {}

    override suspend fun setEnabledIn(ids: List<Long>, enabled: Boolean) {
        ids.forEach { id -> records[id]?.let { records[id] = it.copy(enabled = enabled) } }
    }

    override suspend fun deleteRecords(ids: List<Long>) {
        ids.forEach { records.remove(it) }
    }

    override suspend fun deleteTargets(ids: List<Long>) {
        targets.keys.removeAll { it.first in ids }
    }
}

class FakeOutboxDao : OutboxDao {
    val items = linkedMapOf<Long, OutboxItem>()
    override suspend fun deleteFor(txIds: List<Long>) {
        txIds.forEach { items.remove(it) }
    }

    override suspend fun upsert(item: OutboxItem) {
        items[item.transactionId] = item
    }

    override suspend fun due(now: Long): List<OutboxItem> = items.values.filter { it.nextAttemptAt <= now }
    override fun count(): Flow<Int> = flowOf(items.size)
    override fun all(): Flow<List<OutboxItem>> = flowOf(items.values.toList())

    override suspend fun delete(txId: Long) {
        items.remove(txId)
    }

    override suspend fun makeAllDue() {
        items.replaceAll { _, item -> item.copy(nextAttemptAt = 0) }
    }
}

/** Only the members used by the repositories under test do anything; the rest are not reached. */
class UnusedNotificationDao : NotificationDao {
    override suspend fun clearTransactionLinks(txIds: List<Long>) = error("not used")
    override suspend fun deleteRecords(ids: List<Long>) = error("not used")
    override suspend fun insert(n: CapturedNotification): Long = error("not used")
    override suspend fun get(id: Long): CapturedNotification? = null
    override fun recent(limit: Int): Flow<List<CapturedNotification>> = emptyFlow()
    override fun unlinked(status: NotifStatus): Flow<List<CapturedNotification>> = emptyFlow()
    override suspend fun newerThan(id: Long): Int = 0
    override suspend fun setResult(id: Long, status: NotifStatus, note: String?, ruleId: Long?, txId: Long?) = error("not used")
    override suspend fun setLocation(id: Long, latitude: Double, longitude: Double) = error("not used")
}

class CountingSendScheduler : SendScheduler {
    var requests = 0
    override fun requestSend() {
        requests++
    }
}

object NoopNotificationHandler : NotificationHandler {
    override suspend fun process(notificationId: Long) {}
}

/** Settings kept in memory, with the same rules as the real ones: each destination has its own values. */
class FakeDestinationSettings(private val fixedInstallId: String = "install001") : DestinationSettings {
    private val active = MutableStateFlow(DestinationType.MONEYMATTER)
    private val configs = mutableMapOf<DestinationType, Map<String, String>>()
    private val catalogs = mutableMapOf<DestinationType, Catalog>()
    private val defaults = mutableMapOf<DestinationType, String?>()
    private val memos = mutableMapOf<Pair<DestinationType, String>, String>()

    override var activeDestination: DestinationType
        get() = active.value
        set(value) {
            active.value = value
        }

    override val activeDestinationChanges: Flow<DestinationType> get() = active

    override fun installId(): String = fixedInstallId

    override fun config(type: DestinationType): Map<String, String> = configs[type].orEmpty()

    override fun saveConfig(type: DestinationType, values: Map<String, String>) {
        configs[type] = values
        memos.keys.removeAll { it.first == type }
    }

    override fun clearConfig(type: DestinationType) {
        configs.remove(type)
        memos.keys.removeAll { it.first == type }
    }

    override fun catalog(type: DestinationType): Catalog = catalogs[type] ?: Catalog.EMPTY

    override fun saveCatalog(type: DestinationType, catalog: Catalog) {
        catalogs[type] = catalog
    }

    override fun defaultAccountId(type: DestinationType): String? = defaults[type]

    override fun setDefaultAccountId(type: DestinationType, accountId: String?) {
        defaults[type] = accountId
    }

    override fun memoValue(type: DestinationType, key: String): String? = memos[type to key]

    override fun setMemoValue(type: DestinationType, key: String, value: String?) {
        if (value == null) memos.remove(type to key) else memos[type to key] = value
    }
}

/**
 * A provider for tests. Its destination reaches no network: it connects to an empty catalog and sends nothing,
 * so a test can save and switch destinations without any request going out.
 */
class FakeProvider(
    override val type: DestinationType,
    override val fields: List<ConfigField>,
    override val capabilities: Capabilities = Capabilities(
        remoteAccounts = false,
        remoteCategories = false,
        requiresAccount = false,
        supportsLocation = false,
    ),
) : DestinationProvider {
    override fun create(values: Map<String, String>, memo: DestinationMemo): Destination = object : Destination {
        override val type = this@FakeProvider.type
        override val capabilities = this@FakeProvider.capabilities
        override suspend fun connect(): Catalog = Catalog.EMPTY
        override suspend fun send(tx: OutgoingTransaction): String? = null
    }
}
