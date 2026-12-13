package com.example.bankingconnector.ui.outbox

import com.example.bankingconnector.ui.components.emptyStateItem
import com.example.bankingconnector.ui.components.NotificationSheet
import com.example.bankingconnector.ui.components.notifStatusLabel
import com.example.bankingconnector.ui.components.notifStatusTone
import com.example.bankingconnector.ui.components.relativeTime
import com.example.bankingconnector.data.CapturedNotification
import com.example.bankingconnector.ui.components.merchantLabel
import com.example.bankingconnector.ui.components.categoryLabel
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
import com.example.bankingconnector.R
import com.example.bankingconnector.ui.components.CardListItem
import com.example.bankingconnector.ui.components.CategoryPickerSheet
import com.example.bankingconnector.data.TransactionRecord
import com.example.bankingconnector.data.TxType
import com.example.bankingconnector.ui.components.AmountText
import com.example.bankingconnector.ui.components.AppIcon
import com.example.bankingconnector.ui.components.DayHeader
import com.example.bankingconnector.ui.components.LocalSnackbarHostState
import com.example.bankingconnector.ui.components.StatusPill
import com.example.bankingconnector.ui.components.Tone
import com.example.bankingconnector.ui.components.TopLevelScaffold
import com.example.bankingconnector.ui.components.categoryPath
import com.example.bankingconnector.ui.components.groupByDay
import com.example.bankingconnector.ui.components.LoadMoreWhenNearEnd
import com.example.bankingconnector.ui.components.groupedItems
import com.example.bankingconnector.ui.components.groupGap
import com.example.bankingconnector.ui.components.groupShapeOf
import com.example.bankingconnector.ui.components.skeletonRows
import androidx.compose.material3.Badge
import com.example.bankingconnector.ui.components.pageLoadingItem
import com.example.bankingconnector.ui.components.shortDateTime
import kotlinx.coroutines.launch
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.activity.compose.BackHandler
import androidx.compose.material3.Checkbox
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import com.example.bankingconnector.ui.components.DeleteDialog
import com.example.bankingconnector.ui.components.DeleteSelectionBar
import com.example.bankingconnector.ui.components.SwipeDeleteBox
import com.example.bankingconnector.ui.components.deleteNames
import com.example.bankingconnector.ui.components.deleteReport
import com.example.bankingconnector.data.repository.DeleteOutcome

/**
 * Transactions waiting for you. Three tabs: To review (approve or reject, swipe either way, with Undo),
 * the send Queue, and what was Sent.
 */
@OptIn(ExperimentalFoundationApi::class, ExperimentalMaterial3Api::class)
@Composable
fun OutboxScreen(vm: OutboxViewModel = hiltViewModel(), focusTransactionId: Long? = null) {
    val state by vm.uiState.collectAsStateWithLifecycle()
    OutboxContent(
        state = state,
        focusTransactionId = focusTransactionId,
        onApprove = vm::onApprove,
        onReject = vm::onReject,
        onRetryQueue = vm::onRetryQueue,
        onSwipe = vm::onSwipe,
        onUndo = vm::onUndo,
        onSetCategory = vm::onSetCategory,
        loadDetails = vm::recordDetails,
        onDeleteTransactions = vm::deleteTransactions,
        canDeleteRemotely = vm::canDeleteRemotely,
        onLoadMoreSent = vm::loadMoreSent,
        onRevealSent = vm::revealSent,
        onRetryNotification = vm::onRetryNotification,
        onIgnoreNotification = vm::onIgnoreNotification,
        onApproveIgnoreRule = vm::onApproveIgnoreRule,
        onRejectIgnoreRule = vm::onRejectIgnoreRule,
    )
}

/** The stateless Outbox: its lists come from [state]; decisions are reported through the callbacks. */
@OptIn(ExperimentalFoundationApi::class, ExperimentalMaterial3Api::class)
@Composable
fun OutboxContent(
    state: OutboxUiState,
    onApprove: (TransactionRecord) -> Unit,
    onReject: (TransactionRecord) -> Unit,
    onRetryQueue: () -> Unit,
    onSwipe: (TransactionRecord, Boolean) -> Unit,
    onUndo: (Long) -> Unit,
    onSetCategory: (TransactionRecord, String?) -> Unit,
    /** A transaction opened from a system message: its tab is selected, it is scrolled to and highlighted. */
    focusTransactionId: Long? = null,
    /** Reads what a transaction's record sheet needs beyond the transaction itself, when the sheet opens. */
    loadDetails: suspend (TransactionRecord) -> RecordDetails = { RecordDetails() },
    /** Deletes transactions from the app, and from their destination too when the flag is set. */
    onDeleteTransactions: (List<TransactionRecord>, Boolean, (DeleteOutcome) -> Unit) -> Unit = { _, _, _ -> },
    /** Whether a transaction can also be deleted from the destination it went to. */
    canDeleteRemotely: (TransactionRecord) -> Boolean = { false },
    /** Loads the next page of sent transactions. Gets how many are shown now, so a page is added only once. */
    onLoadMoreSent: (Int) -> Unit = {},
    /** Loads far enough back to include the sent transaction with this id, when a message opens one not shown yet. */
    onRevealSent: (Long) -> Unit = {},
    /** Runs a notification that needs attention again. The callback gets it as stored now, or null when Claude is unreachable. */
    onRetryNotification: (Long, (CapturedNotification?) -> Unit) -> Unit = { _, _ -> },
    onIgnoreNotification: (Long, (CapturedNotification?) -> Unit) -> Unit = { _, _ -> },
    onApproveIgnoreRule: (Long) -> Unit = {},
    onRejectIgnoreRule: (Long) -> Unit = {},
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
    // The transaction whose record sheet is open. Kept by id, so the sheet shows its latest state.
    var openedId by remember { mutableStateOf<Long?>(null) }
    // Long press starts a selection on the Sent tab, as on the Rules page. Null while nothing is selected.
    var selection by remember { mutableStateOf<Set<Long>?>(null) }
    // The transactions the delete question is about. Null while no question is open.
    var deleting by remember { mutableStateOf<List<TransactionRecord>?>(null) }
    // The notification that needs attention whose sheet is open, by id, and the one whose retry is running.
    var openedAttentionId by remember { mutableStateOf<Long?>(null) }
    var retryingId by remember { mutableStateOf<Long?>(null) }
    val retryOfflineMessage = stringResource(R.string.notif_retry_offline)
    val context = LocalContext.current
    BackHandler(enabled = selection != null) { selection = null }
    LaunchedEffect(tab) { selection = null }
    fun deleteChosen(txs: List<TransactionRecord>, remote: Boolean) {
        deleting = null
        selection = null
        onDeleteTransactions(txs, remote) { outcome ->
            scope.launch { snackbar.showSnackbar(deleteReport(context, outcome)) }
        }
    }

    // Swiped-away items are hidden by the ViewModel until their undo window ends.
    val visiblePending = state.pending

    val reviewList = rememberLazyListState()
    val queueList = rememberLazyListState()
    val sentList = rememberLazyListState()
    sentList.LoadMoreWhenNearEnd(enabled = state.sentHasMore) { onLoadMoreSent(sent.size) }
    // Focus is applied once and saved with the page: leaving the tab drops this composition, and the back stack still
    // holds the old transaction id, so a plain remember would move the tab and scroll again on the next visit.
    var focusHandled by rememberSaveable(focusTransactionId) { mutableStateOf(false) }
    // The focused row keeps its outline only for this visit; a page restored from the back stack has none.
    var highlightedId by remember(focusTransactionId) { mutableStateOf<Long?>(null) }
    LaunchedEffect(focusTransactionId, state) {
        val id = focusTransactionId ?: return@LaunchedEffect
        if (focusHandled) return@LaunchedEffect
        // Sent items are grouped by day, and each day header takes a row too; the helper counts those rows.
        val sentDays = groupByDay(sent) { it.sentAt ?: it.occurredAt }.map { (_, group) -> group.map { it.id } }
        val target = outboxFocusFor(
            transactionId = id,
            reviewIds = visiblePending.map { it.id },
            queueIds = outbox.map { it.transactionId },
            sentDays = sentDays,
            // The notifications that need attention are listed above the transactions in To review.
            reviewFirstRow = state.attention.size,
        )
        // Not in the loaded lists: a sent transaction older than the loaded page. Loading on brings it in.
        if (target == null) {
            onRevealSent(id)
            return@LaunchedEffect
        }
        tab = target.tab
        when (target.tab) {
            0 -> reviewList.scrollToItem(target.row)
            1 -> queueList.scrollToItem(target.row)
            else -> sentList.scrollToItem(target.row)
        }
        highlightedId = id
        focusHandled = true
    }

    val approvedMessage = stringResource(R.string.outbox_approved)
    val rejectedMessage = stringResource(R.string.outbox_rejected)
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

    // Each tab's count is a badge beside its name, shown only when there is something in it.
    val tabs = listOf(
        stringResource(R.string.outbox_tab_review) to visiblePending.size + state.attention.size,
        stringResource(R.string.outbox_tab_queue) to queue,
        stringResource(R.string.outbox_tab_sent) to state.sentTotal,
    )

    deleting?.let { txs ->
        val (remoteNames, unsupportedNames) = deleteNames(txs, canDeleteRemotely)
        DeleteDialog(
            count = txs.size,
            remoteNames = remoteNames,
            unsupportedNames = unsupportedNames,
            onLocal = { deleteChosen(txs, remote = false) },
            onRemote = { deleteChosen(txs, remote = true) },
            onDismiss = { deleting = null },
        )
    }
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
    openedId?.let { id ->
        txById[id]?.let { opened ->
            TransactionSheet(
                tx = opened,
                pair = opened.pairId?.let { txById[it] },
                queued = outbox.firstOrNull { it.transactionId == id },
                loadDetails = loadDetails,
                onDismiss = { openedId = null },
                onDelete = { deleting = listOf(opened); openedId = null },
            )
        }
    }

    // Closes by itself when the notification leaves the list: a retry that made a transaction moves it to To review.
    openedAttentionId?.let { id ->
        state.attention.firstOrNull { it.id == id }?.let { n ->
            NotificationSheet(
                n = n,
                tx = null,
                categoryName = null,
                onChangeCategory = {},
                onRetry = {
                    retryingId = n.id
                    onRetryNotification(n.id) { fresh ->
                        retryingId = null
                        if (fresh == null) scope.launch { snackbar.showSnackbar(retryOfflineMessage) }
                    }
                },
                onIgnore = { onIgnoreNotification(n.id) { } },
                onApproveIgnore = if (n.ruleId?.let { id -> id in state.awaitingIgnoreRuleIds } == true) ({ onApproveIgnoreRule(n.id) }) else null,
                onRejectIgnore = if (n.ruleId?.let { id -> id in state.awaitingIgnoreRuleIds } == true) ({ onRejectIgnoreRule(n.id) }) else null,
                retrying = retryingId == n.id,
                onDismiss = { openedAttentionId = null },
            )
        }
    }

    // A sideways swipe on the page moves to the next or previous tab. Swipes on a card still approve or reject, or delete,
    // because the card takes the drag first.
    val swipeThreshold = with(LocalDensity.current) { 80.dp.toPx() }
    TopLevelScaffold(
        title = stringResource(R.string.tab_outbox),
        bottomBar = {
            selection?.let { chosen ->
                DeleteSelectionBar(
                    count = chosen.size,
                    onCancel = { selection = null },
                    onDelete = { deleting = sent.filter { it.id in chosen } },
                )
            }
        },
    ) { padding ->
        Column(
            Modifier
                .fillMaxSize()
                .padding(padding)
                .pointerInput(Unit) {
                    var total = 0f
                    detectHorizontalDragGestures(
                        onDragStart = { total = 0f },
                        onDragCancel = { total = 0f },
                        onDragEnd = {
                            when {
                                total < -swipeThreshold && tab < tabs.lastIndex -> tab++
                                total > swipeThreshold && tab > 0 -> tab--
                            }
                        },
                        onHorizontalDrag = { _, amount -> total += amount },
                    )
                },
        ) {
            PrimaryTabRow(selectedTabIndex = tab) {
                tabs.forEachIndexed { index, (label, count) ->
                    Tab(selected = tab == index, onClick = { tab = index }, text = { TabLabel(label, count) })
                }
            }
            val listPadding = PaddingValues(start = 16.dp, top = 8.dp, end = 16.dp, bottom = 24.dp)
            when (tab) {
                0 -> LazyColumn(
                    state = reviewList,
                    contentPadding = listPadding,
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    emptyStateItem(
                        show = visiblePending.isEmpty() && state.attention.isEmpty(),
                        icon = Icons.Filled.DoneAll,
                        title = R.string.outbox_empty_title,
                        body = R.string.outbox_empty_body,
                    )
                    items(state.attention, key = { "attention-${it.id}" }) { n ->
                        AttentionCard(
                            n = n,
                            onClick = { openedAttentionId = n.id },
                            modifier = Modifier.animateItem(),
                        )
                    }
                    items(visiblePending, key = { it.id }) { tx ->
                        SwipeableTransactionCard(
                            tx = tx,
                            packageName = state.appPackageByTx[tx.id],
                            categoryName = tx.categoryId?.let { categoryPath(categories, it) },
                            onApprove = { onApprove(tx) },
                            onReject = { onReject(tx) },
                            onSwipe = { approve -> decideBySwipe(tx, approve) },
                            onOpen = { changing = tx },
                            highlighted = tx.id == highlightedId,
                            modifier = Modifier.animateItem(),
                        )
                    }
                }

                1 -> LazyColumn(
                    state = queueList,
                    contentPadding = listPadding,
                ) {
                    item {
                        Row(Modifier.padding(bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                stringResource(R.string.outbox_queue_hint),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.weight(1f),
                            )
                            if (queue > 0) {
                                TextButton(onClick = onRetryQueue) { Text(stringResource(R.string.action_retry_now)) }
                            }
                        }
                    }
                    emptyStateItem(show = outbox.isEmpty(), icon = Icons.Filled.Schedule, title = R.string.outbox_queue_empty_title, body = R.string.outbox_queue_empty_body)
                    groupedItems(outbox, key = { it.transactionId }) { queued, position ->
                        val tx = txById[queued.transactionId]
                        CardListItem(
                            modifier = Modifier.animateItem().focusHighlight(queued.transactionId == highlightedId).groupGap(position),
                            position = position,
                            onClick = tx?.let { t -> { openedId = t.id } },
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
                                        stringResource(R.string.outbox_attempts, queued.attempts),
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
                ) {
                    if (!state.loaded) skeletonRows()
                    emptyStateItem(show = state.loaded && sent.isEmpty(), icon = Icons.Filled.History, title = R.string.outbox_sent_empty_title, body = R.string.outbox_sent_empty_body)
                    groupByDay(sent) { it.sentAt ?: it.occurredAt }.forEach { (day, group) ->
                        stickyHeader(key = "sent-$day") { DayHeader(day, total = sentTotalLabel(group)) }
                        groupedItems(group, key = { it.id }) { tx, position ->
                            val chosen = selection
                            val pick: @Composable () -> Unit = {
                                Checkbox(checked = chosen?.contains(tx.id) == true, onCheckedChange = null)
                            }
                            SwipeDeleteBox(
                                enabled = chosen == null,
                                onDelete = { deleting = listOf(tx) },
                                modifier = Modifier.animateItem().focusHighlight(tx.id == highlightedId).groupGap(position),
                                shape = groupShapeOf(position),
                            ) {
                            CardListItem(
                                position = position,
                                onClick = {
                                    if (chosen != null) {
                                        selection = if (tx.id in chosen) chosen - tx.id else chosen + tx.id
                                    } else {
                                        openedId = tx.id
                                    }
                                },
                                onLongClick = { if (chosen == null) selection = setOf(tx.id) },
                                leading = if (chosen != null) pick else null,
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
                    pageLoadingItem(show = state.sentHasMore)
                }
            }
        }
    }
}

/**
 * A notification that failed and produced no transaction, listed in To review. Its note says why; tapping it opens
 * the notification sheet, where it can be retried.
 */
@Composable
private fun AttentionCard(n: CapturedNotification, onClick: () -> Unit, modifier: Modifier = Modifier) {
    CardListItem(
        modifier = modifier,
        onClick = onClick,
        leading = { AppIcon(n.packageName, size = 36.dp) },
        overline = {
            Text("${n.appLabel}  ·  ${relativeTime(n.postedAt, System.currentTimeMillis())}", style = MaterialTheme.typography.labelSmall)
        },
        headline = {
            Text(n.title.ifBlank { stringResource(R.string.notif_no_title) }, maxLines = 1, overflow = TextOverflow.Ellipsis)
        },
        supporting = { Text(n.note ?: n.text, maxLines = 2, overflow = TextOverflow.Ellipsis) },
        trailing = { StatusPill(label = notifStatusLabel(n.status), tone = notifStatusTone(n.status)) },
    )
}

/** A tab's name, with its count as a badge when it is not zero. */
@Composable
private fun TabLabel(label: String, count: Int) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(label, maxLines = 1)
        if (count > 0) Badge { Text(count.toString()) }
    }
}

/** An outline around the row or card that a notification opened. Nothing when [on] is false. */
@Composable
private fun Modifier.focusHighlight(on: Boolean): Modifier =
    if (on) border(2.dp, MaterialTheme.colorScheme.primary, MaterialTheme.shapes.large) else this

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
    // A short tick when the drag passes the point where a release would approve or reject the transaction.
    val haptics = LocalHapticFeedback.current
    LaunchedEffect(state.targetValue) {
        if (state.targetValue != SwipeToDismissBoxValue.Settled) {
            haptics.performHapticFeedback(HapticFeedbackType.GestureThresholdActivate)
        }
    }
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
                        tx.cardLast4?.let { stringResource(R.string.outbox_card, it) },
                    ).joinToString(" · "),
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.onSurfaceVariant,
                )
                tx.pairId?.let {
                    StatusPill(
                        label = stringResource(
                            if (tx.type == TxType.INCOME) R.string.outbox_transfer_in else R.string.outbox_transfer_out,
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
