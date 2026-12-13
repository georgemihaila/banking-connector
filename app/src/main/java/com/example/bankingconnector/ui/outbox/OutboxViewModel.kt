package com.example.bankingconnector.ui.outbox

import androidx.lifecycle.ViewModel
import java.io.IOException
import androidx.lifecycle.viewModelScope
import com.example.bankingconnector.data.OutboxItem
import com.example.bankingconnector.data.ParseRule
import com.example.bankingconnector.data.CapturedNotification
import com.example.bankingconnector.data.TransactionRecord
import com.example.bankingconnector.data.TxType
import com.example.bankingconnector.data.repository.DecisionQueue
import com.example.bankingconnector.data.repository.Page
import com.example.bankingconnector.data.repository.PAGE_SIZE
import com.example.bankingconnector.data.repository.RuleRepository
import com.example.bankingconnector.data.repository.SettingsRepository
import com.example.bankingconnector.data.repository.TransactionRepository
import com.example.bankingconnector.data.repository.limitToReach
import com.example.bankingconnector.destination.Catalog
import com.example.bankingconnector.net.Category
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject
import com.example.bankingconnector.data.repository.DeleteOutcome

/** How many recent notifications are read to find the app icon of a pending transaction. */
private const val ICON_SOURCE_LIMIT = 100

/** What the Outbox shows: the three lists, their counts, and the names needed to label them. */
data class OutboxUiState(
    /** False until the first read of the stored transactions, so the lists can show placeholders meanwhile. */
    val loaded: Boolean = false,
    /** Transactions waiting for review, without the ones swiped away and still inside their undo window. */
    val pending: List<TransactionRecord> = emptyList(),
    /** The app that produced each pending transaction, for its icon. */
    val appPackageByTx: Map<Long, String> = emptyMap(),
    /** Notifications that failed and produced no transaction. They are listed above [pending] so they can be retried. */
    val attention: List<CapturedNotification> = emptyList(),
    val outbox: List<OutboxItem> = emptyList(),
    val queuedCount: Int = 0,
    /** The sent transactions loaded so far, most recent first. The list grows a page at a time. */
    val sent: List<TransactionRecord> = emptyList(),
    /** Whether more sent transactions are stored beyond [sent]. */
    val sentHasMore: Boolean = false,
    /** How many transactions were sent in all, for the tab's count. */
    val sentTotal: Int = 0,
    /** The transactions the Queue and the record sheets need: queued ones, sent ones loaded, and their transfer legs. */
    val transactionsById: Map<Long, TransactionRecord> = emptyMap(),
    val categories: List<Category> = emptyList(),
    /** Ignore rules Claude proposed that wait for your approval, by rule id. */
    val awaitingIgnoreRuleIds: Set<Long> = emptySet(),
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

    /** How many sent transactions the Sent tab loads. It grows a page at a time as the user scrolls. */
    private val sentLimit = MutableStateFlow(PAGE_SIZE)

    private val sentPage: Flow<Page<TransactionRecord>> = sentLimit.flatMapLatest { limit ->
        transactions.sent(limit).map { Page(it, hasMore = it.size >= limit) }
    }

    private class Ledger(
        val pending: List<TransactionRecord>,
        val sent: Page<TransactionRecord>,
        val sentTotal: Int,
        val outbox: List<OutboxItem>,
        val queued: Int,
    )

    private class Lookups(
        val recent: List<CapturedNotification>,
        val rules: List<ParseRule>,
        val categories: List<Category>,
        val hidden: Set<Long>,
        val attention: List<CapturedNotification>,
    )

    private val ledger = combine(
        transactions.pending,
        sentPage,
        transactions.sentCount,
        transactions.outboxItems,
        transactions.queueCount,
    ) { pending, sent, sentTotal, outbox, queued -> Ledger(pending, sent, sentTotal, outbox, queued) }

    private val lookups = combine(
        // Only the icons of pending transactions need this, and they come from the latest notifications.
        transactions.recentNotifications(ICON_SOURCE_LIMIT),
        ruleRepo.all,
        settings.state,
        decisions.hiddenIds,
        transactions.needingAttention,
    ) { recent, rules, s, hidden, attention -> Lookups(recent, rules, s.categories, hidden, attention) }

    /** The transactions that the Queue and the record sheets read, found by id rather than read as a whole table. */
    private val linked: Flow<Map<Long, TransactionRecord>> = combine(sentPage, transactions.outboxItems) { page, queued ->
        page.items.map { it.id } + queued.map { it.transactionId }
    }.distinctUntilChanged().flatMapLatest { ids ->
        transactions.transactionsByIds(ids).map { txs -> txs.associateBy { it.id } }
    }

    val uiState: StateFlow<OutboxUiState> = combine(ledger, lookups, linked) { l, k, txById ->
        val visible = l.pending.filter { it.id !in k.hidden }
        OutboxUiState(
            loaded = true,
            pending = visible,
            attention = k.attention,
            // The app icon comes from the notification that made the transaction, or from its rule.
            appPackageByTx = visible.mapNotNull { tx ->
                val pkg = k.recent.firstOrNull { it.transactionId == tx.id }?.packageName
                    ?: tx.ruleId?.let { id -> k.rules.firstOrNull { it.id == id }?.packageName }
                pkg?.let { tx.id to it }
            }.toMap(),
            outbox = l.outbox,
            queuedCount = l.queued,
            sent = l.sent.items,
            sentHasMore = l.sent.hasMore,
            sentTotal = l.sentTotal,
            transactionsById = txById,
            categories = k.categories,
            awaitingIgnoreRuleIds = k.rules.filter { it.type == TxType.IGNORE && !it.trusted }.map { it.id }.toSet(),
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), OutboxUiState())

    /**
     * Loads the next page of sent transactions. [shown] is how many the list shows now: a page is added only when the
     * list has caught up with what was asked for, so repeated calls for one page do nothing extra.
     */
    fun loadMoreSent(shown: Int) = sentLimit.update { if (shown >= it) it + PAGE_SIZE else it }

    /** Loads far enough back for the sent transaction with [txId] to be in the list, for one opened from a message. */
    fun revealSent(txId: Long) = viewModelScope.launch {
        val rank = transactions.sentRank(txId)
        sentLimit.update { limitToReach(rank, it) }
    }

    /** Changes a pending transaction's category, and the category of the rule that made it, if it has one. */
    fun onSetCategory(tx: TransactionRecord, categoryId: String?) = viewModelScope.launch {
        transactions.setCategory(tx, categoryId, alsoRule = true)
    }

    /**
     * Runs a notification that needs attention through the processor again. [onDone] gets the notification as it is
     * stored now, or null when Claude could not be reached.
     */
    fun onRetryNotification(id: Long, onDone: (CapturedNotification?) -> Unit) = viewModelScope.launch {
        val fresh = try {
            transactions.retryNotification(id)
        } catch (e: IOException) {
            null
        }
        onDone(fresh)
    }

    /** Marks a notification that needs attention as ignored. [onDone] gets it as it is stored now. */
    fun onIgnoreNotification(id: Long, onDone: (CapturedNotification?) -> Unit) = viewModelScope.launch {
        onDone(transactions.ignoreNotification(id))
    }

    /** Approves the ignore rule Claude proposed for a notification, so it is ignored from now on. */
    fun onApproveIgnoreRule(id: Long) = viewModelScope.launch { transactions.approveIgnoreRule(id) }

    /** Rejects the ignore rule Claude proposed for a notification, which deletes the rule. */
    fun onRejectIgnoreRule(id: Long) = viewModelScope.launch { transactions.rejectIgnoreRule(id) }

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
