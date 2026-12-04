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
import com.example.bankingconnector.ui.components.AppIcon
import com.example.bankingconnector.ui.components.GroupPosition
import com.example.bankingconnector.ui.components.MutedText
import com.example.bankingconnector.ui.components.groupedItems
import com.example.bankingconnector.ui.components.groupGap
import com.example.bankingconnector.ui.components.groupShapeOf
import com.example.bankingconnector.ui.components.skeletonRows
import com.example.bankingconnector.ui.theme.extendedColors
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.FilterChip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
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
    // Ignored notifications are hidden by default; the chip in the list header shows them.
    var showIgnored by rememberSaveable { mutableStateOf(false) }
    val ignoredCount = state.recent.count { it.status == NotifStatus.IGNORED }
    val shown = if (showIgnored) state.recent else state.recent.filter { it.status != NotifStatus.IGNORED }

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
        ) {
            item {
                ListenerStatusRow(
                    listening = state.permissions.listener,
                    lastConnectedAt = state.lastConnectedAt,
                    now = now,
                    server = state.server,
                    destinationName = state.destinationName,
                    destinationType = state.destinationType,
                    modifier = Modifier.padding(bottom = 12.dp),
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
                    onWaitingClick = onOpenOutbox,
                    modifier = Modifier.padding(top = 8.dp),
                )
            }

            if (!state.loaded) {
                item { SectionTitle(stringResource(R.string.home_recent)) }
                skeletonRows()
            } else if (state.recent.isEmpty()) {
                item {
                    EmptyState(
                        icon = Icons.Filled.Notifications,
                        title = stringResource(R.string.home_empty_title),
                        body = stringResource(R.string.home_empty_body),
                    )
                }
            } else {
                item {
                    RecentHeader(
                        ignored = ignoredCount,
                        showIgnored = showIgnored,
                        onToggleIgnored = { showIgnored = !showIgnored },
                    )
                }
                if (shown.isEmpty()) item {
                    MutedText(
                        stringResource(R.string.home_only_ignored),
                        modifier = Modifier.padding(horizontal = 4.dp, vertical = 8.dp),
                    )
                }
                groupByDay(shown) { it.postedAt }.forEach { (day, group) ->
                    stickyHeader(key = "day-$day") { DayHeader(day) }
                    groupedItems(group, key = { it.id }) { n, position ->
                        val chosen = selection
                        SwipeDeleteBox(
                            enabled = chosen == null,
                            onDelete = { deleting = listOf(n) },
                            modifier = Modifier.animateItem().groupGap(position),
                            shape = groupShapeOf(position),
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
                                position = position,
                            )
                        }
                    }
                }
                pageLoadingItem(show = state.recentHasMore)
            }
        }
    }
}

/**
 * The listener's state as one line: a live dot, whether it is listening, the destination's status and when the
 * listener last connected.
 */
@Composable
private fun ListenerStatusRow(
    listening: Boolean,
    lastConnectedAt: Long,
    now: Long,
    server: ServerStatus,
    destinationName: String,
    destinationType: DestinationType,
    modifier: Modifier = Modifier,
) {
    val parts = listOf(
        stringResource(if (listening) R.string.home_listening else R.string.home_not_listening),
        serverLabel(server, destinationName),
        stringResource(R.string.home_last_connected, relativeTimeOrNever(lastConnectedAt, now)),
    )
    Row(
        modifier.fillMaxWidth().padding(horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        LiveDot(color = if (listening) extendedColors.success else MaterialTheme.colorScheme.error, pulsing = listening)
        Spacer(Modifier.width(10.dp))
        DestinationIcon(destinationType, size = 20.dp)
        Spacer(Modifier.width(8.dp))
        Text(
            text = parts.joinToString("  ·  "),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** A small dot that pulses outward while the listener is running, so "live" is visible at a glance. */
@Composable
private fun LiveDot(color: Color, pulsing: Boolean) {
    Box(Modifier.size(12.dp), contentAlignment = Alignment.Center) {
        if (pulsing) {
            val transition = rememberInfiniteTransition(label = "live-dot")
            val scale by transition.animateFloat(
                initialValue = 1f,
                targetValue = 2.2f,
                animationSpec = infiniteRepeatable(tween(1600), RepeatMode.Restart),
                label = "live-dot-scale",
            )
            val halo by transition.animateFloat(
                initialValue = 0.5f,
                targetValue = 0f,
                animationSpec = infiniteRepeatable(tween(1600), RepeatMode.Restart),
                label = "live-dot-alpha",
            )
            Box(
                Modifier
                    .size(8.dp)
                    .graphicsLayer {
                        scaleX = scale
                        scaleY = scale
                        alpha = halo
                    }
                    .background(color, CircleShape),
            )
        }
        Box(Modifier.size(8.dp).background(color, CircleShape))
    }
}

/** The destination's status as a short phrase for the status line. */
@Composable
private fun serverLabel(server: ServerStatus, destinationName: String): String = when (server) {
    ServerStatus.Unknown -> stringResource(R.string.home_server_checking, destinationName)
    ServerStatus.NotSetUp -> stringResource(R.string.home_server_not_set_up, destinationName)
    ServerStatus.Connected -> stringResource(R.string.home_server_connected, destinationName)
    is ServerStatus.Unreachable -> stringResource(R.string.home_server_unreachable, destinationName)
    is ServerStatus.Rejected -> stringResource(R.string.home_server_rejected, destinationName)
}

/** The Overview: what is waiting for review and what is queued, as large numbers on a tonal card. */
@Composable
private fun SummaryCard(waiting: Int, queued: Int, onWaitingClick: () -> Unit, modifier: Modifier = Modifier) {
    Card(
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(stringResource(R.string.home_summary), style = MaterialTheme.typography.titleMedium)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                StatTile(
                    value = waiting,
                    label = stringResource(R.string.home_waiting_review),
                    onClick = onWaitingClick,
                    modifier = Modifier.weight(1f),
                )
                StatTile(
                    value = queued,
                    label = stringResource(R.string.home_queued),
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

@Composable
private fun StatTile(value: Int, label: String, modifier: Modifier = Modifier, onClick: (() -> Unit)? = null) {
    Surface(
        modifier = modifier.then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier),
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceContainerHighest,
    ) {
        Column(Modifier.padding(14.dp)) {
            // The number eases to its new value when it changes, instead of jumping.
            AnimatedContent(targetState = value, label = "stat-value") { count ->
                Text(
                    text = count.toString(),
                    style = MaterialTheme.typography.headlineLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }
            Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** The "Recent notifications" title, with a chip that shows or hides the ignored ones. */
@Composable
private fun RecentHeader(ignored: Int, showIgnored: Boolean, onToggleIgnored: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(start = 4.dp, end = 4.dp, top = 16.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            stringResource(R.string.home_recent),
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.weight(1f),
        )
        if (ignored > 0) {
            FilterChip(
                selected = showIgnored,
                onClick = onToggleIgnored,
                label = { Text(stringResource(R.string.home_show_ignored, ignored)) },
            )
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
    position: GroupPosition,
    modifier: Modifier = Modifier,
) {
    val leading: @Composable () -> Unit = if (selecting) {
        { Checkbox(checked = checked, onCheckedChange = null) }
    } else {
        { AppIcon(n.packageName, size = 36.dp) }
    }
    CardListItem(
        modifier = modifier,
        position = position,
        onClick = onClick,
        onLongClick = onLongClick,
        leading = leading,
        overline = { Text("${n.appLabel}  ·  ${relativeTime(n.postedAt, now)}", style = MaterialTheme.typography.labelSmall) },
        headline = {
            Text(n.title.ifBlank { stringResource(R.string.notif_no_title) }, maxLines = 1, overflow = TextOverflow.Ellipsis)
        },
        supporting = { Text(n.text, maxLines = 2, overflow = TextOverflow.Ellipsis) },
        trailing = {
            Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                if (tx != null) AmountText(tx, style = MaterialTheme.typography.labelLarge)
                StatusPill(label = notifStatusLabel(n.status), tone = notifStatusTone(n.status))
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
