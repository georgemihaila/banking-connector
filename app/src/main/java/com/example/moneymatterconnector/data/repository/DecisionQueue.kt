package com.example.moneymatterconnector.data.repository

import com.example.moneymatterconnector.data.TransactionRecord
import com.example.moneymatterconnector.di.ApplicationScope
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Singleton

/** A swipe decision that is not final yet. It is committed when its timer ends, or at once if another decision replaces it. */
private class PendingDecision(val tx: TransactionRecord, val approve: Boolean, val job: Job)

/**
 * Swipe decisions with an undo window. A decision is only hidden until the window ends, then it is approved or
 * rejected for real. The queue lives for the whole app, so a pending decision still commits if the screen that
 * made it is closed during the window.
 */
@Singleton
class DecisionQueue @Inject constructor(
    @param:ApplicationScope private val scope: CoroutineScope,
    private val transactions: TransactionRepository,
) {
    private val undecided = LinkedHashMap<Long, PendingDecision>()
    private val _hiddenIds = MutableStateFlow<Set<Long>>(emptySet())

    /** Transactions with a decision still inside its undo window. The outbox hides them meanwhile. */
    val hiddenIds: StateFlow<Set<Long>> = _hiddenIds.asStateFlow()

    /**
     * Approves or rejects after the undo window. Until then the transaction is only hidden, so [undo] can bring
     * it back. Making a second decision commits the first one straight away.
     */
    fun decide(tx: TransactionRecord, approve: Boolean) {
        undecided.keys.toList().forEach { commit(it) }
        val job = scope.launch {
            delay(UNDO_WINDOW_MS)
            commit(tx.id)
        }
        undecided[tx.id] = PendingDecision(tx, approve, job)
        _hiddenIds.value = _hiddenIds.value + legIds(tx)
    }

    /** Cancels a decision that has not been committed yet. */
    fun undo(txId: Long) {
        val decision = undecided.remove(txId) ?: return
        decision.job.cancel()
        _hiddenIds.value = _hiddenIds.value - legIds(decision.tx)
    }

    private fun commit(txId: Long) {
        val decision = dropDecision(txId) ?: return
        scope.launch {
            if (decision.approve) transactions.approve(decision.tx) else transactions.reject(decision.tx)
        }
    }

    /** Forgets a pending decision and un-hides its legs. Returns it, or null when there is none. */
    private fun dropDecision(txId: Long): PendingDecision? {
        val decision = undecided.remove(txId) ?: return null
        decision.job.cancel()
        _hiddenIds.value = _hiddenIds.value - legIds(decision.tx)
        return decision
    }

    private fun legIds(tx: TransactionRecord): Set<Long> = setOfNotNull(tx.id, tx.pairId)

    private companion object {
        /** How long a swipe can be undone before it is sent or rejected for real. */
        const val UNDO_WINDOW_MS = 5_000L
    }
}
