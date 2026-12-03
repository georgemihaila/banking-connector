package com.example.moneymatterconnector.pipeline

import com.example.moneymatterconnector.data.AppDatabase
import com.example.moneymatterconnector.data.Settings
import com.example.moneymatterconnector.data.TxState
import com.example.moneymatterconnector.domain.RuleEngine
import com.example.moneymatterconnector.net.MoneyMatterClientFactory
import javax.inject.Inject
import kotlin.math.min

/**
 * Sends queued transactions to MoneyMatter. Failed sends stay in the outbox with an exponential
 * backoff (30 s doubling up to 1 h), so nothing is lost while the server is unreachable.
 */
class OutboxSender @Inject constructor(
    private val db: AppDatabase,
    private val settings: Settings,
    private val moneyMatterFactory: MoneyMatterClientFactory,
    private val notifier: OutcomeNotifier,
) {
    private companion object {
        /** MoneyMatter refuses longer notes. */
        const val MAX_NOTE_LENGTH = 1000
    }

    /** Returns the number of transactions sent in this pass. */
    suspend fun sendDue(): Int {
        var sent = 0
        val now = System.currentTimeMillis()
        for (item in db.outbox().due(now)) {
            val tx = db.transactions().get(item.transactionId)
            if (tx == null || tx.state != TxState.QUEUED) {
                db.outbox().delete(item.transactionId)
                continue
            }
            try {
                if (!settings.hasServer) error("MoneyMatter server is not configured")
                val accountId = tx.accountId ?: error("No MoneyMatter account is chosen for this app")
                val client = moneyMatterFactory.create()
                val tagId = settings.autoImportTagId
                    ?: client.ensureAutoImportTag().also { settings.autoImportTagId = it }
                // The note is the original notification text; the location is where the phone was when it arrived.
                val source = tx.notificationId?.let { db.notifications().get(it) }
                val note = source
                    ?.let { RuleEngine.notificationText(it.title, it.text, separator = "\n") }
                    ?.take(MAX_NOTE_LENGTH)
                    ?.takeIf { it.isNotBlank() }
                val location = source?.let { s ->
                    s.latitude?.let { lat -> s.longitude?.let { lon -> lat to lon } }
                }
                client.createTransaction(tx, accountId, tx.categoryId, tagId, note, location)
                db.transactions().setState(tx.id, TxState.SENT, System.currentTimeMillis())
                db.outbox().delete(item.transactionId)
                // Clears the "not sent, will retry" message from an earlier failed attempt.
                if (item.attempts > 0) notifier.cancel(OutcomeNotifier.TAG_SEND, tx.id)
                sent++
            } catch (e: Exception) {
                val attempts = item.attempts + 1
                val delayMs = min(30_000L shl min(attempts, 7), 3_600_000L)
                val reason = e.message?.take(160) ?: e.javaClass.simpleName
                db.outbox().upsert(
                    item.copy(
                        attempts = attempts,
                        lastError = e.message?.take(300) ?: e.javaClass.simpleName,
                        nextAttemptAt = System.currentTimeMillis() + delayMs,
                    )
                )
                // Only the first failure is announced; later retries would just repeat it.
                if (item.attempts == 0) {
                    notifier.show(
                        OutcomeNotifier.TAG_SEND,
                        tx.id,
                        Outcomes.sendFailed(tx, reason),
                        openNotificationId = tx.notificationId,
                    )
                }
            }
        }
        return sent
    }
}
