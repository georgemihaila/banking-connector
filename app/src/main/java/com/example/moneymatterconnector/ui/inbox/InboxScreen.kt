package com.example.moneymatterconnector.ui.inbox

import com.example.moneymatterconnector.ui.components.emptyStateItem
import com.example.moneymatterconnector.ui.components.merchantLabel
import com.example.moneymatterconnector.ui.components.categoryLabel
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DoneAll
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.moneymatterconnector.R
import com.example.moneymatterconnector.ui.components.CardListItem
import com.example.moneymatterconnector.ui.components.CategoryPickerSheet
import com.example.moneymatterconnector.data.TransactionRecord
import com.example.moneymatterconnector.data.TxType
import com.example.moneymatterconnector.ui.components.AmountText
import com.example.moneymatterconnector.ui.components.AppIcon
import com.example.moneymatterconnector.ui.components.DayHeader
import com.example.moneymatterconnector.ui.components.LocalSnackbarHostState
import com.example.moneymatterconnector.ui.components.StatusPill
import com.example.moneymatterconnector.ui.components.Tone
import com.example.moneymatterconnector.ui.components.TopLevelScaffold
import com.example.moneymatterconnector.ui.components.categoryPath
import com.example.moneymatterconnector.ui.components.groupByDay
import com.example.moneymatterconnector.ui.components.shortDateTime
import kotlinx.coroutines.launch

/**
 * Transactions waiting for you. Three tabs: To review (approve or reject, swipe either way, with Undo),
 * the send Queue, and what was Sent.
 */
@OptIn(ExperimentalFoundationApi::class, ExperimentalMaterial3Api::class)
@Composable
fun InboxScreen(vm: InboxViewModel = hiltViewModel(), focusTransactionId: Long? = null) {
    val state by vm.uiState.collectAsStateWithLifecycle()
    InboxContent(
        state = state,
        focusTransactionId = focusTransactionId,
        onApprove = vm::onApprove,
        onReject = vm::onReject,
        onRetryQueue = vm::onRetryQueue,
        onSwipe = vm::onSwipe,
        onUndo = vm::onUndo,
        onSetCategory = vm::onSetCategory,
    )
}

/** The stateless Inbox: its lists come from [state]; decisions are reported through the callbacks. */
@OptIn(ExperimentalFoundationApi::class, ExperimentalMaterial3Api::class)
@Composable
fun InboxContent(
    state: InboxUiState,
    onApprove: (TransactionRecord) -> Unit,
    onReject: (TransactionRecord) -> Unit,
    onRetryQueue: () -> Unit,
    onSwipe: (TransactionRecord, Boolean) -> Unit,
    onUndo: (Long) -> Unit,
    onSetCategory: (TransactionRecord, String?) -> Unit,
    /** A transaction opened from a system message: its tab is selected, it is scrolled to and highlighted. */
    focusTransactionId: Long? = null,
) {
    val queue = state.queuedCount
    val outbox = state.outbox
    val sent = state.sent
    val txById = state.transactionsById
    val categories = state.categories
    val snackbar = LocalSnackbarHostState.current
    val scope = rememberCoroutineScope()
    var tab by rememberSaveable { mutableIntStateOf(0) }
    // The pending transaction whose category is being changed, if any.
    var changing by remember { mutableStateOf<TransactionRecord?>(null) }

    // Swiped-away items are hidden by the ViewModel until their undo window ends.
    val visiblePending = state.pending

    val reviewList = rememberLazyListState()
    val queueList = rememberLazyListState()
    val sentList = rememberLazyListState()
    // Focus is applied once, when the transaction is first found in one of the lists.
    var focusHandled by remember(focusTransactionId) { mutableStateOf(false) }
    LaunchedEffect(focusTransactionId, state) {
        val id = focusTransactionId ?: return@LaunchedEffect
        if (focusHandled) return@LaunchedEffect
        val reviewIndex = visiblePending.indexOfFirst { it.id == id }
        if (reviewIndex >= 0) {
            tab = 0
            reviewList.scrollToItem(REVIEW_FIRST_ROW + reviewIndex)
            focusHandled = true
            return@LaunchedEffect
        }
        val queueIndex = outbox.indexOfFirst { it.transactionId == id }
        if (queueIndex >= 0) {
            tab = 1
            queueList.scrollToItem(QUEUE_FIRST_ROW + queueIndex)
            focusHandled = true
            return@LaunchedEffect
        }
        // Sent items are grouped by day, and each day header takes a row too.
        var row = 0
        for ((_, group) in groupByDay(sent) { it.sentAt ?: it.occurredAt }) {
            val position = group.indexOfFirst { it.id == id }
            if (position >= 0) {
                tab = 2
                sentList.scrollToItem(row + 1 + position)
                focusHandled = true
                return@LaunchedEffect
            }
            row += 1 + group.size
        }
    }

    val approvedMessage = stringResource(R.string.inbox_approved)
    val rejectedMessage = stringResource(R.string.inbox_rejected)
    val undoLabel = stringResource(R.string.action_undo)

    /** Shows the Undo snackbar for a swipe. Taking Undo brings the transaction back; otherwise it is committed. */
    fun decideBySwipe(tx: TransactionRecord, approve: Boolean) {
        onSwipe(tx, approve)
        scope.launch {
            val result = snackbar.showSnackbar(
                message = if (approve) approvedMessage else rejectedMessage,
                actionLabel = undoLabel,
                duration = SnackbarDuration.Short,
            )
            if (result == SnackbarResult.ActionPerformed) onUndo(tx.id)
        }
    }

    val tabs = listOf(
        stringResource(R.string.inbox_tab_review, visiblePending.size),
        stringResource(R.string.inbox_tab_queue, queue),
        stringResource(R.string.inbox_tab_sent, sent.size),
    )

    changing?.let { tx ->
        CategoryPickerSheet(
            categories = categories,
            selectedId = tx.categoryId,
            onSelect = { id ->
                changing = null
                onSetCategory(tx, id)
            },
            onDismiss = { changing = null },
        )
    }

    TopLevelScaffold(title = stringResource(R.string.tab_inbox)) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            PrimaryTabRow(selectedTabIndex = tab) {
                tabs.forEachIndexed { index, label ->
                    Tab(selected = tab == index, onClick = { tab = index }, text = { Text(label, maxLines = 1) })
                }
            }
            val listPadding = PaddingValues(start = 16.dp, top = 8.dp, end = 16.dp, bottom = 24.dp)
            when (tab) {
                0 -> LazyColumn(
                    state = reviewList,
                    contentPadding = listPadding,
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    item {
                        Text(
                            stringResource(R.string.inbox_intro),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    emptyStateItem(show = visiblePending.isEmpty(), icon = Icons.Filled.DoneAll, title = R.string.inbox_empty_title, body = R.string.inbox_empty_body)
                    items(visiblePending, key = { it.id }) { tx ->
                        SwipeableTransactionCard(
                            tx = tx,
                            packageName = state.appPackageByTx[tx.id],
                            categoryName = tx.categoryId?.let { categoryPath(categories, it) },
                            onApprove = { onApprove(tx) },
                            onReject = { onReject(tx) },
                            onSwipe = { approve -> decideBySwipe(tx, approve) },
                            onOpen = { changing = tx },
                            highlighted = tx.id == focusTransactionId,
                            modifier = Modifier.animateItem(),
                        )
                    }
                }

                1 -> LazyColumn(
                    state = queueList,
                    contentPadding = listPadding,
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    item {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                stringResource(R.string.inbox_queue_hint),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.weight(1f),
                            )
                            if (queue > 0) {
                                TextButton(onClick = onRetryQueue) { Text(stringResource(R.string.action_retry_now)) }
                            }
                        }
                    }
                    emptyStateItem(show = outbox.isEmpty(), icon = Icons.Filled.Schedule, title = R.string.inbox_queue_empty_title, body = R.string.inbox_queue_empty_body)
                    items(outbox, key = { it.transactionId }) { queued ->
                        val tx = txById[queued.transactionId]
                        CardListItem(
                            modifier = Modifier.animateItem().focusHighlight(queued.transactionId == focusTransactionId),
                            leading = {
                                Icon(
                                    imageVector = if (queued.lastError != null) Icons.Filled.ErrorOutline else Icons.Filled.Schedule,
                                    contentDescription = null,
                                    tint = if (queued.lastError != null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            },
                            headline = { Text(merchantLabel(tx)) },
                            supporting = {
                                Column {
                                    Text(
                                        stringResource(R.string.inbox_attempts, queued.attempts),
                                        style = MaterialTheme.typography.bodySmall,
                                    )
                                    queued.lastError?.let {
                                        Text(
                                            it,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.error,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                }
                            },
                            trailing = {
                                tx?.let { AmountText(it, style = MaterialTheme.typography.bodyLarge) }
                            },
                        )
                    }
                }

                else -> LazyColumn(
                    state = sentList,
                    contentPadding = listPadding,
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    emptyStateItem(show = sent.isEmpty(), icon = Icons.Filled.History, title = R.string.inbox_sent_empty_title, body = R.string.inbox_sent_empty_body)
                    groupByDay(sent) { it.sentAt ?: it.occurredAt }.forEach { (day, group) ->
                        stickyHeader(key = "sent-$day") { DayHeader(day) }
                        items(group, key = { it.id }) { tx ->
                            CardListItem(
                                modifier = Modifier.animateItem().focusHighlight(tx.id == focusTransactionId),
                                headline = { Text(merchantLabel(tx)) },
                                supporting = {
                                    Text(
                                        categoryLabel(categories, tx.categoryId, stringResource(R.string.no_category)),
                                        style = MaterialTheme.typography.bodySmall,
                                    )
                                },
                                trailing = {
                                    Column(horizontalAlignment = Alignment.End) {
                                        AmountText(tx, style = MaterialTheme.typography.bodyLarge)
                                        Text(
                                            shortDateTime(tx.sentAt ?: tx.occurredAt),
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                },
                            )
                        }
                    }
                }
            }
        }
    }
}

/** An outline around the row or card that a notification opened. Nothing when [on] is false. */
@Composable
private fun Modifier.focusHighlight(on: Boolean): Modifier =
    if (on) border(2.dp, MaterialTheme.colorScheme.primary, MaterialTheme.shapes.large) else this

/** Rows before the first transaction in each list: the explanation at the top of Review, and the hint above Queue. */
private const val REVIEW_FIRST_ROW = 1
private const val QUEUE_FIRST_ROW = 1

/**
 * A card for one transaction awaiting review. Swipe right to approve, left to reject; the buttons do the same
 * at once. Swipes go through [onSwipe], which offers Undo.
 */
@OptIn(ExperimentalMaterial3Api::class)
// confirmValueChange is deprecated in favour of dynamic anchors. It still decides which swipes commit,
// so it stays until the card is rewritten on anchored draggables.
@Suppress("DEPRECATION")
@Composable
private fun SwipeableTransactionCard(
    tx: TransactionRecord,
    packageName: String?,
    categoryName: String?,
    onApprove: () -> Unit,
    onReject: () -> Unit,
    onSwipe: (approve: Boolean) -> Unit,
    onOpen: () -> Unit,
    highlighted: Boolean,
    modifier: Modifier = Modifier,
) {
    val state = rememberSwipeToDismissBoxState(
        confirmValueChange = { value ->
            when (value) {
                SwipeToDismissBoxValue.StartToEnd -> {
                    onSwipe(true)
                    true
                }
                SwipeToDismissBoxValue.EndToStart -> {
                    onSwipe(false)
                    true
                }
                SwipeToDismissBoxValue.Settled -> false
            }
        },
    )
    val scheme = MaterialTheme.colorScheme
    SwipeToDismissBox(
        state = state,
        modifier = modifier.fillMaxWidth(),
        backgroundContent = {
            val approving = state.targetValue == SwipeToDismissBoxValue.StartToEnd
            val rejecting = state.targetValue == SwipeToDismissBoxValue.EndToStart
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .clip(MaterialTheme.shapes.large)
                    .background(
                        when {
                            approving -> scheme.primaryContainer
                            rejecting -> scheme.errorContainer
                            else -> scheme.surface
                        }
                    )
                    .padding(horizontal = 24.dp),
                contentAlignment = if (rejecting) Alignment.CenterEnd else Alignment.CenterStart,
            ) {
                if (approving) Icon(Icons.Filled.Check, contentDescription = stringResource(R.string.action_approve), tint = scheme.onPrimaryContainer)
                if (rejecting) Icon(Icons.Filled.Close, contentDescription = stringResource(R.string.action_reject), tint = scheme.onErrorContainer)
            }
        },
    ) {
        // Tapping the card opens the category picker; the buttons and swipes still approve or reject.
        Card(
            onClick = onOpen,
            modifier = Modifier.fillMaxWidth().focusHighlight(highlighted),
            shape = MaterialTheme.shapes.large,
            colors = CardDefaults.cardColors(containerColor = scheme.surfaceContainerLow),
        ) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    if (packageName != null) AppIcon(packageName, size = 36.dp)
                    Column(Modifier.weight(1f)) {
                        Text(
                            merchantLabel(tx),
                            style = MaterialTheme.typography.titleMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            categoryName ?: stringResource(R.string.no_category),
                            style = MaterialTheme.typography.bodySmall,
                            color = scheme.onSurfaceVariant,
                        )
                    }
                    AmountText(tx, style = MaterialTheme.typography.titleMedium)
                }
                Text(
                    listOfNotNull(
                        shortDateTime(tx.occurredAt),
                        tx.cardLast4?.let { stringResource(R.string.inbox_card, it) },
                    ).joinToString(" · "),
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.onSurfaceVariant,
                )
                tx.pairId?.let {
                    StatusPill(
                        label = stringResource(
                            if (tx.type == TxType.INCOME) R.string.inbox_transfer_in else R.string.inbox_transfer_out,
                        ),
                        tone = Tone.PRIMARY,
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilledTonalButton(onClick = onApprove) { Text(stringResource(R.string.action_approve)) }
                    TextButton(onClick = onReject) { Text(stringResource(R.string.action_reject)) }
                }
            }
        }
    }
}
