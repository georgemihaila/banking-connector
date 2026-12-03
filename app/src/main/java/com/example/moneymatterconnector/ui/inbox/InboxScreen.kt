package com.example.moneymatterconnector.ui.inbox

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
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
import androidx.compose.material3.ListItem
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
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
import com.example.moneymatterconnector.data.TransactionRecord
import com.example.moneymatterconnector.data.TxType
import com.example.moneymatterconnector.ui.AppViewModel
import com.example.moneymatterconnector.ui.components.AmountText
import com.example.moneymatterconnector.ui.components.AppIcon
import com.example.moneymatterconnector.ui.components.DayHeader
import com.example.moneymatterconnector.ui.components.EmptyState
import com.example.moneymatterconnector.ui.components.LocalSnackbarHostState
import com.example.moneymatterconnector.ui.components.StatusPill
import com.example.moneymatterconnector.ui.components.Tone
import com.example.moneymatterconnector.ui.components.TopLevelScaffold
import com.example.moneymatterconnector.ui.components.categoryPath
import com.example.moneymatterconnector.ui.components.groupByDay
import com.example.moneymatterconnector.ui.components.rowColors
import com.example.moneymatterconnector.ui.components.shortDateTime
import kotlinx.coroutines.launch

/**
 * Transactions waiting for you. Three tabs: To review (approve or reject, swipe either way, with Undo),
 * the send Queue, and what was Sent.
 */
@OptIn(ExperimentalFoundationApi::class, ExperimentalMaterial3Api::class)
@Composable
fun InboxScreen(vm: AppViewModel = hiltViewModel()) {
    val pending by vm.pending.collectAsStateWithLifecycle(initialValue = emptyList())
    val queue by vm.queueCount.collectAsStateWithLifecycle(initialValue = 0)
    val outbox by vm.outbox.collectAsStateWithLifecycle(initialValue = emptyList())
    val sent by vm.sent.collectAsStateWithLifecycle(initialValue = emptyList())
    val transactions by vm.transactions.collectAsStateWithLifecycle(initialValue = emptyList())
    val recent by vm.recent.collectAsStateWithLifecycle(initialValue = emptyList())
    val rules by vm.rules.collectAsStateWithLifecycle(initialValue = emptyList())
    val hidden by vm.hiddenIds.collectAsStateWithLifecycle(initialValue = emptySet())
    val settings by vm.settings.collectAsStateWithLifecycle()
    val categories = settings.categories
    val txById = remember(transactions) { transactions.associateBy { it.id } }
    val snackbar = LocalSnackbarHostState.current
    val scope = rememberCoroutineScope()
    var tab by rememberSaveable { mutableIntStateOf(0) }

    // Swiped-away items stay hidden until their undo window ends.
    val visiblePending = pending.filter { it.id !in hidden }

    // The app icon comes from the notification that made the transaction, or from its rule.
    fun packageFor(tx: TransactionRecord): String? =
        recent.firstOrNull { it.transactionId == tx.id }?.packageName
            ?: tx.ruleId?.let { id -> rules.firstOrNull { it.id == id }?.packageName }

    val approvedMessage = stringResource(R.string.inbox_approved)
    val rejectedMessage = stringResource(R.string.inbox_rejected)
    val undoLabel = stringResource(R.string.action_undo)

    /** Shows the Undo snackbar for a swipe. Taking Undo brings the transaction back; otherwise it is committed. */
    fun decideBySwipe(tx: TransactionRecord, approve: Boolean) {
        vm.decideWithUndo(tx, approve)
        scope.launch {
            val result = snackbar.showSnackbar(
                message = if (approve) approvedMessage else rejectedMessage,
                actionLabel = undoLabel,
                duration = SnackbarDuration.Short,
            )
            if (result == SnackbarResult.ActionPerformed) vm.undoDecision(tx.id)
        }
    }

    val tabs = listOf(
        stringResource(R.string.inbox_tab_review, visiblePending.size),
        stringResource(R.string.inbox_tab_queue, queue),
        stringResource(R.string.inbox_tab_sent, sent.size),
    )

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
                    if (visiblePending.isEmpty()) {
                        item {
                            EmptyState(
                                icon = Icons.Filled.DoneAll,
                                title = stringResource(R.string.inbox_empty_title),
                                body = stringResource(R.string.inbox_empty_body),
                            )
                        }
                    }
                    items(visiblePending, key = { it.id }) { tx ->
                        SwipeableTransactionCard(
                            tx = tx,
                            packageName = packageFor(tx),
                            categoryName = tx.categoryId?.let { categoryPath(categories, it) },
                            onApprove = { vm.approve(tx) },
                            onReject = { vm.reject(tx) },
                            onSwipe = { approve -> decideBySwipe(tx, approve) },
                            modifier = Modifier.animateItem(),
                        )
                    }
                }

                1 -> LazyColumn(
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
                                TextButton(onClick = { vm.retryQueue() }) { Text(stringResource(R.string.action_retry_now)) }
                            }
                        }
                    }
                    if (outbox.isEmpty()) {
                        item {
                            EmptyState(
                                icon = Icons.Filled.Schedule,
                                title = stringResource(R.string.inbox_queue_empty_title),
                                body = stringResource(R.string.inbox_queue_empty_body),
                            )
                        }
                    }
                    items(outbox, key = { it.transactionId }) { queued ->
                        val tx = txById[queued.transactionId]
                        ListItem(
                            modifier = Modifier.animateItem().clip(MaterialTheme.shapes.medium),
                            colors = rowColors(),
                            leadingContent = {
                                Icon(
                                    imageVector = if (queued.lastError != null) Icons.Filled.ErrorOutline else Icons.Filled.Schedule,
                                    contentDescription = null,
                                    tint = if (queued.lastError != null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            },
                            headlineContent = { Text(tx?.merchant ?: stringResource(R.string.unknown_merchant)) },
                            supportingContent = {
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
                            trailingContent = {
                                tx?.let { AmountText(it.amountMinor, it.currency, it.type, style = MaterialTheme.typography.bodyLarge) }
                            },
                        )
                    }
                }

                else -> LazyColumn(
                    contentPadding = listPadding,
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    if (sent.isEmpty()) {
                        item {
                            EmptyState(
                                icon = Icons.Filled.History,
                                title = stringResource(R.string.inbox_sent_empty_title),
                                body = stringResource(R.string.inbox_sent_empty_body),
                            )
                        }
                    }
                    groupByDay(sent) { it.sentAt ?: it.occurredAt }.forEach { (day, group) ->
                        stickyHeader(key = "sent-$day") { DayHeader(day) }
                        items(group, key = { it.id }) { tx ->
                            ListItem(
                                modifier = Modifier.animateItem().clip(MaterialTheme.shapes.medium),
                                colors = rowColors(),
                                headlineContent = { Text(tx.merchant ?: stringResource(R.string.unknown_merchant)) },
                                supportingContent = {
                                    Text(
                                        tx.categoryId?.let { categoryPath(categories, it) } ?: stringResource(R.string.no_category),
                                        style = MaterialTheme.typography.bodySmall,
                                    )
                                },
                                trailingContent = {
                                    Column(horizontalAlignment = Alignment.End) {
                                        AmountText(tx.amountMinor, tx.currency, tx.type, style = MaterialTheme.typography.bodyLarge)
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
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = MaterialTheme.shapes.large,
            colors = CardDefaults.cardColors(containerColor = scheme.surfaceContainerLow),
        ) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    if (packageName != null) AppIcon(packageName, size = 36.dp)
                    Column(Modifier.weight(1f)) {
                        Text(
                            tx.merchant ?: stringResource(R.string.unknown_merchant),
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
                    AmountText(tx.amountMinor, tx.currency, tx.type, style = MaterialTheme.typography.titleMedium)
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
