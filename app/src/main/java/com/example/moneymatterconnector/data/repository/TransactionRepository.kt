package com.example.moneymatterconnector.data.repository

import com.example.moneymatterconnector.data.CapturedNotification
import com.example.moneymatterconnector.data.MonitoredApp
import com.example.moneymatterconnector.data.NotifStatus
import com.example.moneymatterconnector.data.NotificationDao
import com.example.moneymatterconnector.data.OutboxDao
import com.example.moneymatterconnector.data.OutboxItem
import com.example.moneymatterconnector.data.RuleDao
import com.example.moneymatterconnector.data.TransactionDao
import com.example.moneymatterconnector.data.TransactionRecord
import com.example.moneymatterconnector.data.TxState
import com.example.moneymatterconnector.data.saveRule
import com.example.moneymatterconnector.destination.DestinationSettings
import com.example.moneymatterconnector.pipeline.NotificationHandler
import com.example.moneymatterconnector.work.SendScheduler
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

/** What a simulated notification did. [status] is null when the run failed before a result was stored. */
data class SimulationResult(
    val status: NotifStatus?,
    val note: String?,
    val transaction: TransactionRecord?,
)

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
) {
    val pending: Flow<List<TransactionRecord>> = transactions.byState(TxState.PENDING_REVIEW)
    val sent: Flow<List<TransactionRecord>> = transactions.sent()
    val all: Flow<List<TransactionRecord>> = transactions.all()
    val recentNotifications: Flow<List<CapturedNotification>> = notifications.recent()
    val outboxItems: Flow<List<OutboxItem>> = outbox.all()
    val queueCount: Flow<Int> = outbox.count()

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

    /** Runs [action] on each leg of [tx] (the transaction and its pair) that is still waiting for review. */
    private suspend fun forPendingLegs(tx: TransactionRecord, action: suspend (TransactionRecord) -> Unit) {
        val legs = listOfNotNull(tx, tx.pairId?.let { transactions.get(it) })
        for (leg in legs) {
            if (leg.state == TxState.PENDING_REVIEW) action(leg)
        }
    }
}
