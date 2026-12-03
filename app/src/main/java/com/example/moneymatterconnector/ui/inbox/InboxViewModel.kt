package com.example.moneymatterconnector.ui.inbox

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.moneymatterconnector.data.OutboxItem
import com.example.moneymatterconnector.data.ParseRule
import com.example.moneymatterconnector.data.CapturedNotification
import com.example.moneymatterconnector.data.TransactionRecord
import com.example.moneymatterconnector.data.repository.DecisionQueue
import com.example.moneymatterconnector.data.repository.RuleRepository
import com.example.moneymatterconnector.data.repository.SettingsRepository
import com.example.moneymatterconnector.data.repository.TransactionRepository
import com.example.moneymatterconnector.net.Category
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

/** What the Inbox shows: the three lists, their counts, and the names needed to label them. */
data class InboxUiState(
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

@HiltViewModel
class InboxViewModel @Inject constructor(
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

    val uiState: StateFlow<InboxUiState> = combine(ledger, lookups) { l, k ->
        val visible = l.pending.filter { it.id !in k.hidden }
        InboxUiState(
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
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), InboxUiState())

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
}
