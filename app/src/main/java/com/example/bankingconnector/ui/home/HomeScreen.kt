package com.example.bankingconnector.ui.home

import com.example.bankingconnector.ui.components.CardListItem
import com.example.bankingconnector.ui.components.relativeTimeOrNever
import android.Manifest
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.produceState
import androidx.compose.runtime.saveable.rememberSaveable
import kotlinx.coroutines.delay
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import com.example.bankingconnector.R
import com.example.bankingconnector.data.CapturedNotification
import com.example.bankingconnector.data.NotifStatus
import com.example.bankingconnector.data.TransactionRecord
import com.example.bankingconnector.data.TxState
import com.example.bankingconnector.data.repository.ServerStatus
import com.example.bankingconnector.destination.DestinationType
import com.example.bankingconnector.ui.PermissionsCard
import com.example.bankingconnector.ui.appDetailsIntent
import com.example.bankingconnector.ui.components.AmountText
import com.example.bankingconnector.ui.components.DestinationIcon
import com.example.bankingconnector.ui.components.CategoryPickerSheet
import com.example.bankingconnector.ui.components.DayHeader
import com.example.bankingconnector.ui.components.EmptyState
import com.example.bankingconnector.ui.components.SectionTitle
import com.example.bankingconnector.ui.components.StatusPill
import com.example.bankingconnector.ui.components.Tone
import com.example.bankingconnector.ui.components.TopLevelScaffold
import com.example.bankingconnector.ui.components.categoryPath
import com.example.bankingconnector.ui.components.groupByDay
import com.example.bankingconnector.ui.components.listContentPadding
import com.example.bankingconnector.ui.components.LoadMoreWhenNearEnd
import com.example.bankingconnector.ui.components.pageLoadingItem
import com.example.bankingconnector.ui.components.notifStatusLabel
import com.example.bankingconnector.ui.components.notifStatusTone
import com.example.bankingconnector.ui.components.RecordSheet
import com.example.bankingconnector.ui.components.relativeTime
import com.example.bankingconnector.ui.components.rememberResumeKey
import com.example.bankingconnector.ui.components.shortDateTime
import com.example.bankingconnector.ui.components.txStateLabel
import androidx.activity.compose.BackHandler
import androidx.compose.material3.Checkbox
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.launch
import com.example.bankingconnector.data.repository.DeleteOutcome
import com.example.bankingconnector.ui.components.DeleteDialog
import com.example.bankingconnector.ui.components.DeleteSelectionBar
import com.example.bankingconnector.ui.components.LocalSnackbarHostState
import com.example.bankingconnector.ui.components.SwipeDeleteBox
import com.example.bankingconnector.ui.components.deleteNames
import com.example.bankingconnector.ui.components.deleteReport

/**
 * Overview: listener status, the permissions warning, a summary of what needs you, and recent notifications.
 * This is the stateful entry point; it reads the ViewModel and forwards the permission requests.
 */
@Composable
fun HomeScreen(vm: HomeViewModel = hiltViewModel(), onOpenOutbox: () -> Unit, focusNotificationId: Long? = null) {
    val state by vm.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val resume = rememberResumeKey()
    LaunchedEffect(resume) { vm.onResume() }

    val lifecycleOwner = LocalLifecycleOwner.current
    LaunchedEffect(lifecycleOwner) {
        lifecycleOwner.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            while (true) {
                vm.refreshServer()
                delay(60_000)
            }
        }
    }

    // One launcher for every runtime permission: the permission to ask for is passed to launch().
    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        vm.onResume()
    }

    HomeContent(
        state = state,
        focusNotificationId = focusNotificationId,
        onOpenOutbox = onOpenOutbox,
        onSetCategory = vm::onSetCategory,
        onOpenListenerSettings = { context.startActivity(vm.listenerSettingsIntent()) },
        onRequestNotifications = { permissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS) },
        onOpenBatterySettings = { context.startActivity(vm.batteryIntent()) },
        onRequestLocation = { permissionLauncher.launch(Manifest.permission.ACCESS_FINE_LOCATION) },
        onOpenAppSettings = { context.startActivity(appDetailsIntent(context)) },
        onDeleteNotifications = vm::deleteNotifications,
        canDeleteRemotely = vm::canDeleteRemotely,
        onLoadMore = vm::loadMoreNotifications,
        onRevealNotification = vm::revealNotification,
    )
}

/** The stateless Home page: everything it shows comes from [state]; actions are reported through the callbacks. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun HomeContent(
    state: HomeUiState,
    onOpenOutbox: () -> Unit,
    onSetCategory: (TransactionRecord, String?, Boolean) -> Unit,
    onOpenListenerSettings: () -> Unit,
    onRequestNotifications: () -> Unit,
    onOpenBatterySettings: () -> Unit,
    onRequestLocation: () -> Unit,
    onOpenAppSettings: () -> Unit,
    /** A notification opened from a system message: its detail sheet opens once. */
    focusNotificationId: Long? = null,
    /** Deletes the chosen notifications and their transactions. With the flag, also from their destination. */
    onDeleteNotifications: (Set<Long>, Boolean, (DeleteOutcome) -> Unit) -> Unit = { _, _, _ -> },
    /** Whether a transaction can also be deleted from the destination it went to. */
    canDeleteRemotely: (TransactionRecord) -> Boolean = { false },
    /** Loads the next page of notifications. Gets how many are shown now, so a page is added only once. */
    onLoadMore: (Int) -> Unit = {},
    /** Loads far enough back to include the notification with this id, when a message opens one that is not shown yet. */
    onRevealNotification: (Long) -> Unit = {},
) {
    val categories = state.categories
    val txById = state.transactionsById
    var selected by remember { mutableStateOf<CapturedNotification?>(null) }
    // Long press starts a selection, as on the Rules page. Null while nothing is selected.
    var selection by remember { mutableStateOf<Set<Long>?>(null) }
    // The notifications the delete question is about. Null while no question is open.
    var deleting by remember { mutableStateOf<List<CapturedNotification>?>(null) }
    val scope = rememberCoroutineScope()
    val snackbar = LocalSnackbarHostState.current
    val context = LocalContext.current
    BackHandler(enabled = selection != null) { selection = null }
    fun deleteChosen(chosen: List<CapturedNotification>, remote: Boolean) {
        deleting = null
        selection = null
        onDeleteNotifications(chosen.map { it.id }.toSet(), remote) { outcome ->
            scope.launch { snackbar.showSnackbar(deleteReport(context, outcome)) }
        }
    }
    var changing by remember { mutableStateOf<TransactionRecord?>(null) }
    // Set after a category is picked for a rule-made transaction: asks whether the rule should change too.
    var chosen by remember { mutableStateOf<Pair<TransactionRecord, String?>?>(null) }
    // The focused notification is opened once, so dismissing its sheet does not bring it back. It is saved with the
    // page, not just remembered: switching tabs leaves this page's composition, and the back stack still holds the
    // old notification id, so a plain remember would open the same sheet again on the next visit to Home.
    // The MoneyMatter status is only checked while this page is resumed: once on arrival, then every minute.
    var focusHandled by rememberSaveable(focusNotificationId) { mutableStateOf(false) }

    // Relative times are read again every 30 seconds, so "5 min. ago" keeps counting while the page is open.
    val now by produceState(System.currentTimeMillis()) {
        while (true) {
            delay(30_000)
            value = System.currentTimeMillis()
        }
    }

    LaunchedEffect(focusNotificationId, state.recent) {
        val id = focusNotificationId ?: return@LaunchedEffect
        // The list fills in after the first composition, so wait until it has rows.
        if (focusHandled || state.recent.isEmpty()) return@LaunchedEffect
        val target = state.recent.firstOrNull { it.id == id }
        // Older than the loaded page: load on, and the list comes back here with it in.
        if (target == null) {
            onRevealNotification(id)
            return@LaunchedEffect
        }
        focusHandled = true
        selected = target
    }

    changing?.let { tx ->
        CategoryPickerSheet(
            categories = categories,
            selectedId = tx.categoryId,
            onSelect = { id ->
                changing = null
                if (tx.ruleId == null) onSetCategory(tx, id, false) else chosen = tx to id
            },
            onDismiss = { changing = null },
        )
    }
    chosen?.let { (tx, id) ->
        AlertDialog(
            onDismissRequest = { chosen = null },
            title = { Text(stringResource(R.string.home_also_rule_title)) },
            text = { Text(stringResource(R.string.home_also_rule_text)) },
            confirmButton = {
                Button(onClick = {
                    onSetCategory(tx, id, true)
                    chosen = null
                }) { Text(stringResource(R.string.action_rule_too)) }
            },
            dismissButton = {
                TextButton(onClick = {
                    onSetCategory(tx, id, false)
                    chosen = null
                }) { Text(stringResource(R.string.action_this_one_only)) }
            },
        )
    }
    selected?.let { n ->
        val tx = n.transactionId?.let { txById[it] }
        NotificationSheet(
            n = n,
            tx = tx,
            categoryName = tx?.categoryId?.let { categoryPath(categories, it) },
            onChangeCategory = {
                selected = null
                changing = tx
            },
            onDismiss = { selected = null },
        )
    }

    deleting?.let { chosen ->
        val txs = chosen.mapNotNull { n -> n.transactionId?.let { txById[it] } }
        val (remoteNames, unsupportedNames) = deleteNames(txs, canDeleteRemotely)
        DeleteDialog(
            count = chosen.size,
            remoteNames = remoteNames,
            unsupportedNames = unsupportedNames,
            onLocal = { deleteChosen(chosen, remote = false) },
            onRemote = { deleteChosen(chosen, remote = true) },
            onDismiss = { deleting = null },
        )
    }

    val listState = rememberLazyListState()
    listState.LoadMoreWhenNearEnd(enabled = state.recentHasMore) { onLoadMore(state.recent.size) }

    TopLevelScaffold(
        title = stringResource(R.string.tab_home),
        bottomBar = {
            selection?.let { chosenIds ->
                DeleteSelectionBar(
                    count = chosenIds.size,
                    onCancel = { selection = null },
                    onDelete = { deleting = state.recent.filter { it.id in chosenIds } },
                )
            }
        },
    ) { padding ->
        LazyColumn(
            state = listState,
            contentPadding = listContentPadding(padding),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            item {
                ListenerStatusRow(
                    listening = state.permissions.listener,
                    lastConnectedAt = state.lastConnectedAt,
                    now = now,
                    server = state.server,
                    destinationName = state.destinationName,
                    destinationType = state.destinationType,
                )
            }
            item {
                PermissionsCard(
                    state = state.permissions,
                    onOpenListenerSettings = onOpenListenerSettings,
                    onRequestNotifications = onRequestNotifications,
                    onOpenBatterySettings = onOpenBatterySettings,
                    onRequestLocation = onRequestLocation,
                    onOpenAppSettings = onOpenAppSettings,
                )
            }
            item {
                SummaryCard(
                    waiting = state.pendingCount,
                    queued = state.queuedCount,
                    lastCapturedAt = state.lastCapturedAt,
                    onWaitingClick = onOpenOutbox,
                    now = now,
                )
            }
            if (state.recent.isEmpty()) {
                item {
                    EmptyState(
                        icon = Icons.Filled.Notifications,
                        title = stringResource(R.string.home_empty_title),
                        body = stringResource(R.string.home_empty_body),
                    )
                }
            } else {
                item { SectionTitle(stringResource(R.string.home_recent)) }
                groupByDay(state.recent) { it.postedAt }.forEach { (day, group) ->
                    stickyHeader(key = "day-$day") { DayHeader(day) }
                    items(group, key = { it.id }) { n ->
                        val chosen = selection
                        SwipeDeleteBox(
                            enabled = chosen == null,
                            onDelete = { deleting = listOf(n) },
                            modifier = Modifier.animateItem(),
                        ) {
                            NotificationRow(
                                n = n,
                                tx = n.transactionId?.let { txById[it] },
                                selecting = chosen != null,
                                checked = chosen?.contains(n.id) == true,
                                onClick = {
                                    if (chosen != null) {
                                        selection = if (n.id in chosen) chosen - n.id else chosen + n.id
                                    } else {
                                        selected = n
                                    }
                                },
                                onLongClick = { if (chosen == null) selection = setOf(n.id) },
                                now = now,
                            )
                        }
                    }
                }
                pageLoadingItem(show = state.recentHasMore)
            }
        }
    }
}

@Composable
private fun ListenerStatusRow(
    listening: Boolean,
    lastConnectedAt: Long,
    now: Long,
    server: ServerStatus,
    destinationName: String,
    destinationType: DestinationType,
) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        StatusPill(
            label = stringResource(if (listening) R.string.home_listening else R.string.home_not_listening),
            tone = if (listening) Tone.SUCCESS else Tone.ERROR,
        )
        Spacer(Modifier.width(8.dp))
        DestinationIcon(destinationType, size = 24.dp)
        Spacer(Modifier.width(6.dp))
        ServerPill(server, destinationName)
        Spacer(Modifier.weight(1f))
        Text(
            text = stringResource(
                R.string.home_last_connected,
                relativeTimeOrNever(lastConnectedAt, now),
            ),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/** Green when the active destination answers and the sign-in works, red when it cannot be reached or refuses. */
@Composable
private fun ServerPill(server: ServerStatus, destinationName: String) {
    val (label, tone) = when (server) {
        ServerStatus.Unknown -> stringResource(R.string.home_server_checking, destinationName) to Tone.NEUTRAL
        ServerStatus.NotSetUp -> stringResource(R.string.home_server_not_set_up, destinationName) to Tone.NEUTRAL
        ServerStatus.Connected -> stringResource(R.string.home_server_connected, destinationName) to Tone.SUCCESS
        is ServerStatus.Unreachable -> stringResource(R.string.home_server_unreachable, destinationName) to Tone.ERROR
        is ServerStatus.Rejected -> stringResource(R.string.home_server_rejected, destinationName) to Tone.ERROR
    }
    StatusPill(label = label, tone = tone)
}

@Composable
private fun SummaryCard(waiting: Int, queued: Int, lastCapturedAt: Long, onWaitingClick: () -> Unit, now: Long) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.primaryContainer,
            contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
        ),
    ) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(stringResource(R.string.home_summary), style = MaterialTheme.typography.titleMedium)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                StatTile(
                    value = waiting.toString(),
                    label = stringResource(R.string.home_waiting_review),
                    onClick = onWaitingClick,
                    modifier = Modifier.weight(1f),
                )
                StatTile(
                    value = queued.toString(),
                    label = stringResource(R.string.home_queued),
                    modifier = Modifier.weight(1f),
                )
                StatTile(
                    value = relativeTimeOrNever(lastCapturedAt, now),
                    label = stringResource(R.string.home_last_capture),
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

@Composable
private fun StatTile(value: String, label: String, modifier: Modifier = Modifier, onClick: (() -> Unit)? = null) {
    Surface(
        modifier = modifier.then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
    ) {
        Column(Modifier.padding(12.dp)) {
            Text(
                text = value,
                style = MaterialTheme.typography.titleLarge,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun NotificationRow(
    n: CapturedNotification,
    tx: TransactionRecord?,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    selecting: Boolean,
    checked: Boolean,
    now: Long,
    modifier: Modifier = Modifier,
) {
    val pick: @Composable () -> Unit = { Checkbox(checked = checked, onCheckedChange = null) }
    CardListItem(
        modifier = modifier,
        onClick = onClick,
        onLongClick = onLongClick,
        leading = if (selecting) pick else null,
        overline = { Text(n.appLabel, style = MaterialTheme.typography.labelSmall) },
        headline = {
            Text(n.title.ifBlank { stringResource(R.string.notif_no_title) }, maxLines = 1, overflow = TextOverflow.Ellipsis)
        },
        supporting = { Text(n.text, maxLines = 2, overflow = TextOverflow.Ellipsis) },
        trailing = {
            Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                StatusPill(label = notifStatusLabel(n.status), tone = notifStatusTone(n.status))
                Text(
                    relativeTime(n.postedAt, now),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
    )
}

@Composable
private fun NotificationSheet(
    n: CapturedNotification,
    tx: TransactionRecord?,
    categoryName: String?,
    onChangeCategory: () -> Unit,
    onDismiss: () -> Unit,
) {
    val created = tx != null && n.status == NotifStatus.TRANSACTION
    RecordSheet(
        sourceLabel = n.appLabel,
        statusLabel = notifStatusLabel(n.status),
        statusTone = notifStatusTone(n.status),
        onDismiss = onDismiss,
    ) {
        Text(n.title.ifBlank { stringResource(R.string.notif_no_title) }, style = MaterialTheme.typography.titleLarge)
        Text(n.text, style = MaterialTheme.typography.bodyLarge)
        n.note?.let {
            Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Text(
            shortDateTime(n.postedAt),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        if (tx != null && created) {
            HorizontalDivider()
            Row(verticalAlignment = Alignment.CenterVertically) {
                AmountText(
                    tx = tx,
                    modifier = Modifier.weight(1f),
                    style = MaterialTheme.typography.titleLarge,
                )
                StatusPill(label = txStateLabel(tx.state))
            }
            Text(
                stringResource(R.string.notif_category, categoryName ?: stringResource(R.string.none)),
                style = MaterialTheme.typography.bodyMedium,
            )
            if (tx.state == TxState.SENT) {
                Text(
                    stringResource(R.string.notif_sent_change_in_app),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                Button(onClick = onChangeCategory) { Text(stringResource(R.string.action_change_category)) }
            }
        }
    }
}
