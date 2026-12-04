package com.example.bankingconnector.ui.outbox

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.bankingconnector.data.OutboxItem
import com.example.bankingconnector.data.ParseRule
import com.example.bankingconnector.data.CapturedNotification
import com.example.bankingconnector.data.TransactionRecord
import com.example.bankingconnector.data.repository.DecisionQueue
import com.example.bankingconnector.data.repository.RuleRepository
import com.example.bankingconnector.data.repository.SettingsRepository
import com.example.bankingconnector.data.repository.TransactionRepository
import com.example.bankingconnector.destination.Catalog
import com.example.bankingconnector.net.Category
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject
import com.example.bankingconnector.data.repository.DeleteOutcome

/** What the Outbox shows: the three lists, their counts, and the names needed to label them. */
data class OutboxUiState(
    /** Transactions waiting for review, without the ones swiped away and still inside their undo window. */
    val pending: List<TransactionRecord> = emptyList(),
    /** The app that produced each pending transaction, for its icon. */
    val appPackageByTx: Map<Long, String> = emptyMap(),
    val outbox: List<OutboxItem> = emptyList(),
    val queuedCount: Int = 0,
    val sent: List<TransactionRecord> = emptyList(),
    val transactionsById: Map<Long, TransactionRecord> = emptyMap(),
    val categories: List<Category> = emptyList(),
)

/** Facts for a transaction's record sheet that are read when the sheet opens, not kept in [OutboxUiState]. */
data class RecordDetails(
    /** The notification the transaction came from, if it is still stored. */
    val source: CapturedNotification? = null,
    /** The accounts and categories of the destination the transaction went to. */
    val catalog: Catalog = Catalog.EMPTY,
)

@HiltViewModel
class OutboxViewModel @Inject constructor(
    private val transactions: TransactionRepository,
    private val settings: SettingsRepository,
    private val decisions: DecisionQueue,
    private val ruleRepo: RuleRepository,
) : ViewModel() {

    private class Ledger(
        val pending: List<TransactionRecord>,
        val all: List<TransactionRecord>,
        val sent: List<TransactionRecord>,
        val outbox: List<OutboxItem>,
        val queued: Int,
    )

    private class Lookups(
        val recent: List<CapturedNotification>,
        val rules: List<ParseRule>,
        val categories: List<Category>,
        val hidden: Set<Long>,
    )

    private val ledger = combine(
        transactions.pending,
        transactions.all,
        transactions.sent,
        transactions.outboxItems,
        transactions.queueCount,
    ) { pending, all, sent, outbox, queued -> Ledger(pending, all, sent, outbox, queued) }

    private val lookups = combine(
        transactions.recentNotifications,
        ruleRepo.all,
        settings.state,
        decisions.hiddenIds,
    ) { recent, rules, s, hidden -> Lookups(recent, rules, s.categories, hidden) }

    val uiState: StateFlow<OutboxUiState> = combine(ledger, lookups) { l, k ->
        val visible = l.pending.filter { it.id !in k.hidden }
        OutboxUiState(
            pending = visible,
            // The app icon comes from the notification that made the transaction, or from its rule.
            appPackageByTx = visible.mapNotNull { tx ->
                val pkg = k.recent.firstOrNull { it.transactionId == tx.id }?.packageName
                    ?: tx.ruleId?.let { id -> k.rules.firstOrNull { it.id == id }?.packageName }
                pkg?.let { tx.id to it }
            }.toMap(),
            outbox = l.outbox,
            queuedCount = l.queued,
            sent = l.sent,
            transactionsById = l.all.associateBy { it.id },
            categories = k.categories,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), OutboxUiState())

    /** Changes a pending transaction's category, and the category of the rule that made it, if it has one. */
    fun onSetCategory(tx: TransactionRecord, categoryId: String?) = viewModelScope.launch {
        transactions.setCategory(tx, categoryId, alsoRule = true)
    }

    fun onApprove(tx: TransactionRecord) = viewModelScope.launch { transactions.approve(tx) }
    fun onReject(tx: TransactionRecord) = viewModelScope.launch { transactions.reject(tx) }
    fun onRetryQueue() = viewModelScope.launch { transactions.retryQueue() }

    /** A swipe: committed after the undo window unless [onUndo] is called first. */
    fun onSwipe(tx: TransactionRecord, approve: Boolean) = decisions.decide(tx, approve)
    fun onUndo(txId: Long) = decisions.undo(txId)

    /** Whether [tx] can also be deleted from the destination it went to. */
    fun canDeleteRemotely(tx: TransactionRecord): Boolean = transactions.canDeleteRemotely(tx)

    /** Deletes transactions from the app, and from their destination too when [remote]. [onResult] gets the outcome. */
    fun deleteTransactions(txs: List<TransactionRecord>, remote: Boolean, onResult: (DeleteOutcome) -> Unit) {
        viewModelScope.launch { onResult(transactions.deleteTransactions(txs, remote)) }
    }

    /** Read when a record sheet opens: the notification behind the transaction and its destination's catalog. */
    suspend fun recordDetails(tx: TransactionRecord): RecordDetails = RecordDetails(
        source = tx.notificationId?.let { transactions.notification(it) },
        catalog = settings.catalogFor(tx.destination),
    )
}
