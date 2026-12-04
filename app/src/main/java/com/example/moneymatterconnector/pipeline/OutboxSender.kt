package com.example.moneymatterconnector.pipeline

import com.example.moneymatterconnector.R
import com.example.moneymatterconnector.data.NotificationDao
import com.example.moneymatterconnector.data.OutboxDao
import com.example.moneymatterconnector.data.TransactionDao
import com.example.moneymatterconnector.data.TransactionRecord
import com.example.moneymatterconnector.data.TxState
import com.example.moneymatterconnector.destination.DestinationRegistry
import com.example.moneymatterconnector.destination.DestinationSettings
import com.example.moneymatterconnector.destination.DestinationText
import com.example.moneymatterconnector.destination.GeoPoint
import com.example.moneymatterconnector.destination.OutgoingTransaction
import com.example.moneymatterconnector.domain.RuleEngine
import javax.inject.Inject
import kotlin.math.min

/**
 * Sends queued transactions, each to the destination it was queued for. Failed sends stay in the outbox with an
 * exponential backoff (30 s doubling up to 1 h), so nothing is lost while the service is unreachable. A
 * transaction whose destination is no longer set up stays queued, with the reason, until it is set up again.
 */
class OutboxSender @Inject constructor(
    private val outbox: OutboxDao,
    private val transactions: TransactionDao,
    private val notifications: NotificationDao,
    private val registry: DestinationRegistry,
    private val settings: DestinationSettings,
    private val text: DestinationText,
    private val notices: SendFailureNotices,
) {

    /** Returns the number of transactions sent in this pass. */
    suspend fun sendDue(): Int {
        var sent = 0
        val now = System.currentTimeMillis()
        for (item in outbox.due(now)) {
            val tx = transactions.get(item.transactionId)
            if (tx == null || tx.state != TxState.QUEUED) {
                outbox.delete(item.transactionId)
                continue
            }
            val name = text.nameOf(tx.destination)
            try {
                val destination = registry.forType(tx.destination)
                    ?: error(text.format(R.string.outbox_destination_not_set_up, name))
                if (destination.capabilities.requiresAccount && tx.accountId == null) {
                    error(text.format(R.string.outbox_no_account, name))
                }
                // The note is the original notification text; the location is where the phone was when it arrived.
                val source = tx.notificationId?.let { notifications.get(it) }
                val remoteId = destination.send(
                    OutgoingTransaction(
                        id = tx.id,
                        installId = settings.installId(),
                        type = tx.type,
                        amountMinor = tx.amountMinor,
                        currency = tx.currency,
                        merchant = tx.merchant,
                        cardLast4 = tx.cardLast4,
                        occurredAt = tx.occurredAt,
                        accountId = tx.accountId,
                        categoryId = tx.categoryId,
                        note = source?.let { RuleEngine.notificationText(it.title, it.text, separator = "\n") },
                        location = source?.let { s ->
                            s.latitude?.let { lat -> s.longitude?.let { lon -> GeoPoint(lat, lon) } }
                        },
                    )
                )
                transactions.markSent(tx.id, System.currentTimeMillis(), remoteId)
                outbox.delete(item.transactionId)
                // Clears the "not sent, will retry" message from an earlier failed attempt.
                if (item.attempts > 0) notices.clearSendFailed(tx.id)
                sent++
            } catch (e: Exception) {
                val attempts = item.attempts + 1
                val delayMs = min(30_000L shl min(attempts, 7), 3_600_000L)
                val reason = e.message?.take(160) ?: e.javaClass.simpleName
                outbox.upsert(
                    item.copy(
                        attempts = attempts,
                        lastError = e.message?.take(300) ?: e.javaClass.simpleName,
                        nextAttemptAt = System.currentTimeMillis() + delayMs,
                    )
                )
                // Only the first failure is announced; later retries would just repeat it.
                if (item.attempts == 0) notices.showSendFailed(tx, name, reason)
            }
        }
        return sent
    }
}

/** Tells the user when a send fails, and clears that message once the send works. */
interface SendFailureNotices {
    fun showSendFailed(tx: TransactionRecord, destinationName: String, reason: String)
    fun clearSendFailed(txId: Long)
}
