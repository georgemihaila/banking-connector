package com.example.moneymatterconnector.pipeline

import com.example.moneymatterconnector.AppContainer
import com.example.moneymatterconnector.data.TxState
import kotlin.math.min

/**
 * Sends queued transactions to MoneyMatter. Failed sends stay in the outbox with an exponential
 * backoff (30 s doubling up to 1 h), so nothing is lost while the server is unreachable.
 */
class OutboxSender(private val c: AppContainer) {

    /** Returns the number of transactions sent in this pass. */
    suspend fun sendDue(): Int {
        val db = c.db
        var sent = 0
        val now = System.currentTimeMillis()
        for (item in db.outbox().due(now)) {
            val tx = db.transactions().get(item.transactionId)
            if (tx == null || tx.state != TxState.QUEUED) {
                db.outbox().delete(item.transactionId)
                continue
            }
            try {
                if (!c.settings.hasServer) error("MoneyMatter server is not configured")
                val accountId = tx.accountId ?: error("No MoneyMatter account is chosen for this app")
                c.moneyMatter().createTransaction(tx, accountId, tx.categoryId)
                db.transactions().setState(tx.id, TxState.SENT, System.currentTimeMillis())
                db.outbox().delete(item.transactionId)
                sent++
            } catch (e: Exception) {
                val attempts = item.attempts + 1
                val delayMs = min(30_000L shl min(attempts, 7), 3_600_000L)
                db.outbox().upsert(
                    item.copy(
                        attempts = attempts,
                        lastError = e.message?.take(300) ?: e.javaClass.simpleName,
                        nextAttemptAt = System.currentTimeMillis() + delayMs,
                    )
                )
            }
        }
        return sent
    }
}
