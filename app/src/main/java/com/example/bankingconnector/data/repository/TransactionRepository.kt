package com.example.bankingconnector.data.repository

import com.example.bankingconnector.destination.DestinationRegistry
import kotlin.coroutines.cancellation.CancellationException

import com.example.bankingconnector.data.CapturedNotification
import com.example.bankingconnector.data.MonitoredApp
import com.example.bankingconnector.data.NotifStatus
import com.example.bankingconnector.data.NotificationDao
import com.example.bankingconnector.data.OutboxDao
import com.example.bankingconnector.data.OutboxItem
import com.example.bankingconnector.data.RuleDao
import com.example.bankingconnector.data.TransactionDao
import com.example.bankingconnector.data.TransactionRecord
import com.example.bankingconnector.data.TxState
import com.example.bankingconnector.data.deleteRules
import com.example.bankingconnector.data.saveRule
import com.example.bankingconnector.destination.DestinationSettings
import com.example.bankingconnector.pipeline.NotificationHandler
import com.example.bankingconnector.pipeline.Outcomes
import com.example.bankingconnector.work.SendScheduler
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

/** What a simulated notification did. [status] is null when the run failed before a result was stored. */
data class SimulationResult(
    val status: NotifStatus?,
    val note: String?,
    val transaction: TransactionRecord?,
)

/** What a delete did: how many transactions left the app, and how many the destination refused to delete. */
data class DeleteOutcome(val deleted: Int, val failed: Int)

/**
 * Transactions, the notifications they came from, and the send queue: review decisions, categories,
 * retrying sends, and a simulated notification for testing rules.
 */
@Singleton
class TransactionRepository @Inject constructor(
    private val transactions: TransactionDao,
    private val notifications: NotificationDao,
    private val rules: RuleDao,
    private val outbox: OutboxDao,
    private val sendScheduler: SendScheduler,
    private val processor: NotificationHandler,
    private val settings: DestinationSettings,
    private val registry: DestinationRegistry,
) {
    val pending: Flow<List<TransactionRecord>> = transactions.byState(TxState.PENDING_REVIEW)
    val sentCount: Flow<Int> = transactions.sentCount()
    val outboxItems: Flow<List<OutboxItem>> = outbox.all()
    val queueCount: Flow<Int> = outbox.count()

    /** Notifications that failed and produced no transaction: the ones the Outbox shows so they can be retried. */
    val needingAttention: Flow<List<CapturedNotification>> = notifications.unlinked(NotifStatus.UNCLASSIFIED)

    /** The newest [limit] captured notifications, most recent first. */
    fun recentNotifications(limit: Int): Flow<List<CapturedNotification>> = notifications.recent(limit)

    /** The newest [limit] transactions sent to MoneyMatter, most recent first. */
    fun sent(limit: Int): Flow<List<TransactionRecord>> = transactions.sent(limit)

    /** The transactions with [ids], and the other legs of transfers among them. Only what a screen needs is read. */
    fun transactionsByIds(ids: Collection<Long>): Flow<List<TransactionRecord>> =
        if (ids.isEmpty()) flowOf(emptyList()) else transactions.byIds(ids.distinct())

    /** Zero-based position of a captured notification in [recentNotifications], or 0 when it is not stored. */
    suspend fun notificationRank(notificationId: Long): Int = notifications.newerThan(notificationId)

    /** Zero-based position of a sent transaction in [sent], or 0 when it was not sent. */
    suspend fun sentRank(transactionId: Long): Int = transactions.sentNewerThan(transactionId)

    /**
     * Approving a transaction sends it and marks its rule as trusted, so similar ones send without review.
     * Approving a transfer leg approves its other leg too. Only items still waiting for review are sent.
     */
    suspend fun approve(tx: TransactionRecord) {
        tx.ruleId?.let { rules.trust(it) }
        forPendingLegs(tx) { leg ->
            transactions.setState(leg.id, TxState.QUEUED, null)
            outbox.upsert(OutboxItem(transactionId = leg.id))
        }
        sendScheduler.requestSend()
    }

    suspend fun reject(tx: TransactionRecord) {
        forPendingLegs(tx) { leg ->
            transactions.setState(leg.id, TxState.REJECTED, null)
            outbox.delete(leg.id)
        }
    }

    /** Changes a transaction's category. With [alsoRule], the rule that produced it gets the same category. */
    suspend fun setCategory(tx: TransactionRecord, categoryId: String?, alsoRule: Boolean) {
        transactions.setCategory(tx.id, categoryId)
        if (alsoRule) {
            val destination = settings.activeDestination
            tx.ruleId?.let { ruleId ->
                rules.get(ruleId, destination)?.let { rules.saveRule(it.copy(categoryId = categoryId), destination) }
            }
        }
    }

    /** The transaction a captured notification produced, if any. */
    suspend fun transactionForNotification(notificationId: Long): TransactionRecord? =
        notifications.get(notificationId)?.transactionId?.let { transactions.get(it) }

    /** A captured notification by id, from the stored history. Read off the main thread. */
    suspend fun notification(notificationId: Long): CapturedNotification? =
        withContext(Dispatchers.IO) { notifications.get(notificationId) }

    /**
     * Runs a notification that needs attention through the processor again, as when it was captured, and returns it
     * as it is stored afterwards. A notification that already produced a transaction is returned unchanged.
     * Throws [java.io.IOException] when Claude cannot be reached, so the caller can say so.
     */
    suspend fun retryNotification(notificationId: Long): CapturedNotification? = withContext(Dispatchers.IO) {
        val current = notifications.get(notificationId) ?: return@withContext null
        if (Outcomes.canRetry(current)) processor.process(notificationId)
        notifications.get(notificationId)
    }

    /**
     * Marks a notification that needs attention as ignored, so it leaves the Outbox. It is never recorded as a
     * transaction. Returns it as it is stored afterwards.
     */
    suspend fun ignoreNotification(notificationId: Long): CapturedNotification? = withContext(Dispatchers.IO) {
        val current = notifications.get(notificationId) ?: return@withContext null
        if (Outcomes.canRetry(current)) {
            notifications.setResult(notificationId, NotifStatus.IGNORED, "Ignored by you", current.ruleId, null)
        }
        notifications.get(notificationId)
    }

    /** Approves the ignore rule Claude proposed for [notificationId]: it applies from now on, and the notification is ignored. */
    suspend fun approveIgnoreRule(notificationId: Long) = withContext(Dispatchers.IO) {
        val n = notifications.get(notificationId) ?: return@withContext
        val ruleId = n.ruleId ?: return@withContext
        rules.setTrusted(ruleId, true)
        notifications.setResult(notificationId, NotifStatus.IGNORED, "Ignored by an ignore rule you approved", ruleId, null)
    }

    /** Rejects the ignore rule Claude proposed for [notificationId]: the rule is deleted and the notification needs attention. */
    suspend fun rejectIgnoreRule(notificationId: Long) = withContext(Dispatchers.IO) {
        val n = notifications.get(notificationId) ?: return@withContext
        val ruleId = n.ruleId ?: return@withContext
        rules.deleteRules(listOf(ruleId))
        notifications.setResult(notificationId, NotifStatus.UNCLASSIFIED, "Ignore rule rejected. Retry or ignore this entry.", null, null)
    }

    /** Makes every failed send due at once and asks for the queue to run. */
    suspend fun retryQueue() {
        outbox.makeAllDue()
        sendScheduler.requestSend()
    }

    /**
     * Runs a typed notification through the same steps as a captured one: rules or Claude, duplicate check,
     * review or send queue. Creates real notification and transaction records, so use it deliberately.
     */
    suspend fun simulate(app: MonitoredApp, title: String, text: String): SimulationResult = withContext(Dispatchers.IO) {
        val id = notifications.insert(
            CapturedNotification(
                packageName = app.packageName,
                appLabel = app.label,
                title = title,
                text = text,
                postedAt = System.currentTimeMillis(),
            )
        )
        try {
            processor.process(id)
        } catch (e: Exception) {
            return@withContext SimulationResult(null, "Failed: ${e.message ?: e.javaClass.simpleName}", null)
        }
        val n = notifications.get(id)
        val tx = n?.transactionId?.let { transactions.get(it) }
        SimulationResult(n?.status, n?.note, tx)
    }

    /** Whether [tx] was sent to a destination that can delete it, so the delete can also go there. */
    fun canDeleteRemotely(tx: TransactionRecord): Boolean =
        tx.state == TxState.SENT && tx.remoteId != null &&
            registry.provider(tx.destination)?.capabilities?.supportsRemoteDelete == true

    /**
     * Deletes [txs] from the app, with their other transfer legs. With [remote], each one the destination can delete is
     * deleted there first, and is kept in the app when that fails.
     */
    suspend fun deleteTransactions(txs: Collection<TransactionRecord>, remote: Boolean): DeleteOutcome =
        withContext(Dispatchers.IO) {
            val legs = LinkedHashMap<Long, TransactionRecord>()
            for (tx in txs) {
                legs[tx.id] = tx
                tx.pairId?.let { transactions.get(it) }?.let { legs[it.id] = it }
            }
            var failed = 0
            val removable = mutableListOf<Long>()
            for (leg in legs.values) {
                if (remote && canDeleteRemotely(leg)) {
                    if (deleteAtDestination(leg)) removable += leg.id else failed++
                } else {
                    removable += leg.id
                }
            }
            if (removable.isNotEmpty()) {
                outbox.deleteFor(removable)
                notifications.clearTransactionLinks(removable)
                transactions.deleteRecords(removable)
            }
            DeleteOutcome(deleted = removable.size, failed = failed)
        }

    /**
     * Deletes captured notifications, and the transactions they produced. A notification stays when its transaction
     * could not be deleted from the destination, so the two are not separated.
     */
    suspend fun deleteNotifications(ids: Collection<Long>, remote: Boolean): DeleteOutcome = withContext(Dispatchers.IO) {
        val txs = ids.mapNotNull { notifications.get(it)?.transactionId }.mapNotNull { transactions.get(it) }
        val outcome = deleteTransactions(txs, remote)
        if (outcome.failed == 0) notifications.deleteRecords(ids.toList())
        outcome
    }

    private suspend fun deleteAtDestination(leg: TransactionRecord): Boolean {
        val remoteId = leg.remoteId ?: return false
        val destination = registry.forType(leg.destination) ?: return false
        return try {
            destination.deleteRemote(remoteId)
            true
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            false
        }
    }

    /** Runs [action] on each leg of [tx] (the transaction and its pair) that is still waiting for review. */
    private suspend fun forPendingLegs(tx: TransactionRecord, action: suspend (TransactionRecord) -> Unit) {
        val legs = listOfNotNull(tx, tx.pairId?.let { transactions.get(it) })
        for (leg in legs) {
            if (leg.state == TxState.PENDING_REVIEW) action(leg)
        }
    }
}
