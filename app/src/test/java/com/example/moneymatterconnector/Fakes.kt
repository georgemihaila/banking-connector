package com.example.moneymatterconnector

import com.example.moneymatterconnector.data.CapturedNotification
import com.example.moneymatterconnector.data.MonitoredApp
import com.example.moneymatterconnector.data.MonitoredAppDao
import com.example.moneymatterconnector.data.NotifStatus
import com.example.moneymatterconnector.data.NotificationDao
import com.example.moneymatterconnector.data.OutboxDao
import com.example.moneymatterconnector.data.OutboxItem
import com.example.moneymatterconnector.data.ParseRule
import com.example.moneymatterconnector.data.RuleDao
import com.example.moneymatterconnector.data.TransactionDao
import com.example.moneymatterconnector.data.TransactionRecord
import com.example.moneymatterconnector.data.TxState
import com.example.moneymatterconnector.pipeline.NotificationHandler
import com.example.moneymatterconnector.work.SendScheduler
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flowOf

/** In-memory stand-ins for the Room DAOs. They keep rows in a map; only the members the tests use do real work. */
class FakeTransactionDao : TransactionDao {
    val rows = linkedMapOf<Long, TransactionRecord>()
    private var nextId = 1L

    override suspend fun insert(t: TransactionRecord): Long {
        val id = nextId++
        rows[id] = t.copy(id = id)
        return id
    }

    override suspend fun get(id: Long): TransactionRecord? = rows[id]

    override fun byState(state: TxState): Flow<List<TransactionRecord>> = flowOf(rows.values.filter { it.state == state })

    override fun sent(): Flow<List<TransactionRecord>> = flowOf(rows.values.filter { it.state == TxState.SENT })

    override fun all(): Flow<List<TransactionRecord>> = flowOf(rows.values.toList())

    override suspend fun setCategory(id: Long, categoryId: String?) {
        rows[id]?.let { rows[id] = it.copy(categoryId = categoryId) }
    }

    override suspend fun similar(amountMinor: Long, currency: String, from: Long, to: Long): List<TransactionRecord> =
        rows.values.filter {
            it.amountMinor == amountMinor && it.currency == currency && it.state != TxState.REJECTED &&
                it.occurredAt in from..to
        }

    override suspend fun setState(id: Long, state: TxState, sentAt: Long?) {
        rows[id]?.let { rows[id] = it.copy(state = state, sentAt = sentAt) }
    }

    override suspend fun setMerchant(id: Long, merchant: String) {
        rows[id]?.let { rows[id] = it.copy(merchant = merchant) }
    }

    override suspend fun setPair(id: Long, pairId: Long?) {
        rows[id]?.let { rows[id] = it.copy(pairId = pairId) }
    }
}

class FakeRuleDao : RuleDao {
    val rules = linkedMapOf<Long, ParseRule>()
    val trusted = mutableSetOf<Long>()

    override suspend fun insert(rule: ParseRule): Long {
        val id = (rules.keys.maxOrNull() ?: 0L) + 1
        rules[id] = rule.copy(id = id)
        return id
    }

    override suspend fun get(id: Long): ParseRule? = rules[id]
    override suspend fun enabledFor(pkg: String): List<ParseRule> = rules.values.filter { it.packageName == pkg && it.enabled }
    override fun all(): Flow<List<ParseRule>> = flowOf(rules.values.toList())

    override suspend fun trust(id: Long) {
        trusted += id
    }

    override suspend fun setEnabled(id: Long, enabled: Boolean) {
        rules[id]?.let { rules[id] = it.copy(enabled = enabled) }
    }

    override suspend fun hit(id: Long) {}

    override suspend fun update(rule: ParseRule) {
        rules[rule.id] = rule
    }

    override suspend fun delete(id: Long) {
        rules.remove(id)
    }

    override suspend fun setEnabledIn(ids: List<Long>, enabled: Boolean) {
        ids.forEach { id -> rules[id]?.let { rules[id] = it.copy(enabled = enabled) } }
    }

    override suspend fun deleteIn(ids: List<Long>) {
        ids.forEach { rules.remove(it) }
    }
}

class FakeOutboxDao : OutboxDao {
    val items = linkedMapOf<Long, OutboxItem>()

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
    override suspend fun insert(n: CapturedNotification): Long = error("not used")
    override suspend fun get(id: Long): CapturedNotification? = null
    override fun recent(): Flow<List<CapturedNotification>> = emptyFlow()
    override suspend fun setResult(id: Long, status: NotifStatus, note: String?, ruleId: Long?, txId: Long?) = error("not used")
    override suspend fun setLocation(id: Long, latitude: Double, longitude: Double) = error("not used")
}

class UnusedMonitoredAppDao : MonitoredAppDao {
    override suspend fun upsert(app: MonitoredApp) = error("not used")
    override suspend fun get(pkg: String): MonitoredApp? = null
    override fun all(): Flow<List<MonitoredApp>> = emptyFlow()
    override suspend fun delete(pkg: String) = error("not used")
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
