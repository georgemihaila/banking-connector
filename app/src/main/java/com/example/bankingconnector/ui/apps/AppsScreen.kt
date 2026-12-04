package com.example.bankingconnector.ui.apps

import com.example.bankingconnector.ui.components.CardListItem
import com.example.bankingconnector.ui.components.GroupPosition
import com.example.bankingconnector.ui.components.groupedItems
import com.example.bankingconnector.ui.components.groupGap
import com.example.bankingconnector.ui.components.EmptyState
import com.example.bankingconnector.ui.components.MutedText
import androidx.compose.material3.FilterChip
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.filled.Apps
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.bankingconnector.R
import com.example.bankingconnector.data.MonitoredApp
import com.example.bankingconnector.data.repository.InstalledApp
import com.example.bankingconnector.domain.presets.BankPreset
import com.example.bankingconnector.domain.presets.BankPresets
import com.example.bankingconnector.net.Account
import com.example.bankingconnector.ui.components.AppIcon
import com.example.bankingconnector.ui.components.FloatingSearch
import com.example.bankingconnector.ui.components.LocalSnackbarHostState
import com.example.bankingconnector.ui.components.SectionTitle
import com.example.bankingconnector.ui.components.TopLevelScaffold
import com.example.bankingconnector.ui.components.listContentPadding
import com.example.bankingconnector.ui.components.nameOf

/**
 * Chooses which apps' notifications are read. Monitored apps are listed first; the rest of the installed apps
 * sit under "Add apps", collapsed until you ask for them.
 */
@OptIn(ExperimentalFoundationApi::class, ExperimentalMaterial3Api::class)
@Composable
fun AppsScreen(vm: AppsViewModel = hiltViewModel()) {
    val state by vm.uiState.collectAsStateWithLifecycle()
    val snackbar = LocalSnackbarHostState.current
    val resources = LocalContext.current.resources
    // Each finished preset import is reported once, as "Added X rules, Y already existed".
    LaunchedEffect(vm) {
        vm.presetImports.collect { result ->
            snackbar.showSnackbar(
                resources.getQuantityString(R.plurals.presets_import_result, result.added, result.added, result.skipped),
            )
        }
    }
    AppsContent(
        state = state,
        onSetEnabled = vm::setEnabled,
        onSetAccount = vm::setAccount,
        onLoadInstalled = vm::loadInstalled,
        onImportPreset = vm::importPreset,
        onRefreshAccounts = vm::refreshAccounts,
    )
}

/**
 * The stateless Apps page. Monitored apps are listed first; the rest of the installed apps
 * sit under "Add apps", collapsed until you ask for them. The installed list is read from the phone only when
 * you ask for it, by [onLoadInstalled]: from the toggle, or from a search.
 */
@OptIn(ExperimentalFoundationApi::class, ExperimentalMaterial3Api::class)
@Composable
fun AppsContent(
    state: AppsUiState,
    onSetEnabled: (InstalledApp, Boolean) -> Unit,
    onSetAccount: (InstalledApp, String?) -> Unit,
    onLoadInstalled: () -> Unit,
    onImportPreset: (BankPreset) -> Unit,
    /** Re-reads the accounts before the account picker opens, so archived ones are not offered. */
    onRefreshAccounts: () -> Unit = {},
) {
    var query by remember { mutableStateOf("") }
    var searchOpen by remember { mutableStateOf(false) }
    var filter by rememberSaveable { mutableStateOf(AppFilter.MONITORED) }
    var accountFor by remember { mutableStateOf<MonitoredApp?>(null) }
    // The preset whose import the user is confirming, if any.
    var presetFor by remember { mutableStateOf<BankPreset?>(null) }
    // The package shown by a long press, for the details dialog.
    var detailFor by remember { mutableStateOf<String?>(null) }
    // The other filters and a search need the installed list, so it is read as soon as one of them is in use.
    val needsInstalled = query.isNotBlank() || filter != AppFilter.MONITORED
    LaunchedEffect(needsInstalled) { if (needsInstalled) onLoadInstalled() }

    val monitored = state.monitored
    val installed = state.installed
    val selectedPkgs = monitored.filter { it.enabled }.map { it.packageName }.toSet()
    val selected = monitored
        .filter { it.enabled && it.label.contains(query, ignoreCase = true) }
        .sortedBy { it.label.lowercase() }
    val accounts = state.accounts
    val defaultAccountId = state.defaultAccountId
    val available = installed.orEmpty()
        .filter { it.packageName !in selectedPkgs }
        .filter { it.label.contains(query, ignoreCase = true) }
        // Suggested apps are the known banking and payment apps among those installed.
        .filter { filter != AppFilter.SUGGESTED || BankPresets.forPackage(it.packageName) != null }
    val showMonitored = filter != AppFilter.SUGGESTED
    val showAvailable = filter != AppFilter.MONITORED

    accountFor?.let { app ->
        AccountSheet(
            accounts = accounts,
            selectedId = app.accountId,
            defaultId = defaultAccountId,
            onSelect = { accountId ->
                onSetAccount(InstalledApp(app.packageName, app.label), accountId)
                accountFor = null
            },
            onDismiss = { accountFor = null },
        )
    }

    presetFor?.let { preset ->
        ImportPresetDialog(
            preset = preset,
            onConfirm = {
                onImportPreset(preset)
                presetFor = null
            },
            onDismiss = { presetFor = null },
        )
    }

    detailFor?.let { pkg ->
        AlertDialog(
            onDismissRequest = { detailFor = null },
            title = { Text(stringResource(R.string.apps_package_title)) },
            text = { Text(pkg, style = MaterialTheme.typography.bodyMedium) },
            confirmButton = { TextButton(onClick = { detailFor = null }) { Text(stringResource(R.string.action_close)) } },
        )
    }

    TopLevelScaffold(
        title = stringResource(R.string.tab_apps),
        floatingActionButton = {
            FloatingSearch(
                modifier = Modifier.imePadding(),
                query = query,
                onQueryChange = { query = it },
                expanded = searchOpen,
                onExpandedChange = { searchOpen = it },
                placeholder = stringResource(R.string.apps_search),
            )
        },
    ) { padding ->
        LazyColumn(contentPadding = listContentPadding(padding)) {
            item {
                Text(
                    stringResource(R.string.apps_intro),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(bottom = 12.dp),
                )
            }
            item { AppFilterChips(selected = filter, onSelect = { filter = it }) }

            if (showMonitored) {
                if (selected.isNotEmpty()) {
                    item { SectionTitle(stringResource(R.string.apps_monitored, selected.size)) }
                    groupedItems(selected, key = { "sel-${it.packageName}" }) { m, position ->
                        MonitoredAppRow(
                            app = m,
                            position = position,
                            accountName = if (m.accountId == null) null else accounts.nameOf(m.accountId),
                            defaultName = accounts.nameOf(defaultAccountId),
                            showAccount = state.requiresAccount || accounts.isNotEmpty(),
                            hasAccounts = accounts.isNotEmpty(),
                            onToggle = { onSetEnabled(InstalledApp(m.packageName, m.label), false) },
                            onOpenAccount = {
                                onRefreshAccounts()
                                accountFor = m
                            },
                            preset = BankPresets.forPackage(m.packageName),
                            onImportPreset = { presetFor = it },
                            onLongClick = { detailFor = m.packageName },
                            modifier = Modifier.animateItem().groupGap(position),
                        )
                    }
                } else if (filter == AppFilter.MONITORED && query.isBlank()) {
                    item {
                        EmptyState(
                            icon = Icons.Filled.Apps,
                            title = stringResource(R.string.apps_monitored_empty_title),
                            body = stringResource(R.string.apps_monitored_empty_body),
                        )
                    }
                }
            }

            if (showAvailable) {
                item {
                    SectionTitle(
                        stringResource(if (filter == AppFilter.SUGGESTED) R.string.apps_suggested else R.string.apps_add),
                    )
                }
                when {
                    installed == null -> item {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(horizontal = 4.dp, vertical = 8.dp),
                        ) {
                            CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                            Spacer(Modifier.size(12.dp))
                            Text(stringResource(R.string.apps_loading), style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                    available.isEmpty() -> item {
                        MutedText(
                            stringResource(
                                if (filter == AppFilter.SUGGESTED) R.string.apps_suggested_empty else R.string.apps_none_left,
                            ),
                            modifier = Modifier.padding(horizontal = 4.dp, vertical = 8.dp),
                        )
                    }
                    else -> groupedItems(available, key = { "avail-${it.packageName}" }) { app, position ->
                        AvailableAppRow(
                            app = app,
                            position = position,
                            onToggle = { onSetEnabled(app, true) },
                            onLongClick = { detailFor = app.packageName },
                            modifier = Modifier.animateItem().groupGap(position),
                        )
                    }
                }
            }
        }
    }
}

/** Which apps the list shows: the ones being read, the known banking apps not yet read, or every installed app. */
private enum class AppFilter(@StringRes val labelRes: Int) {
    MONITORED(R.string.apps_filter_monitored),
    SUGGESTED(R.string.apps_filter_suggested),
    ALL(R.string.apps_filter_all),
}

@Composable
private fun AppFilterChips(selected: AppFilter, onSelect: (AppFilter) -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(bottom = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        AppFilter.entries.forEach { option ->
            FilterChip(
                selected = option == selected,
                onClick = { onSelect(option) },
                label = { Text(stringResource(option.labelRes)) },
            )
        }
    }
}

@Composable
private fun MonitoredAppRow(
    app: MonitoredApp,
    position: GroupPosition,
    accountName: String?,
    defaultName: String?,
    showAccount: Boolean,
    hasAccounts: Boolean,
    onToggle: () -> Unit,
    onOpenAccount: () -> Unit,
    /** The bank's default rules, if a preset covers this app. Null shows no import action. */
    preset: BankPreset?,
    onImportPreset: (BankPreset) -> Unit,
    onLongClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    CardListItem(
        modifier = modifier,
        position = position,
        onLongClick = onLongClick,
        leading = { AppIcon(app.packageName, size = 36.dp) },
        headline = { Text(app.label, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        supporting = {
            Column {
                if (!showAccount) {
                    // The destination takes no account, so there is nothing to pick for this app.
                } else if (!hasAccounts) {
                    Text(stringResource(R.string.apps_load_accounts_hint), style = MaterialTheme.typography.bodySmall)
                } else {
                    Row(
                        Modifier.clickable(onClick = onOpenAccount).padding(top = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = if (accountName != null) stringResource(R.string.apps_account_named, accountName)
                            else stringResource(R.string.apps_account_default, defaultName ?: stringResource(R.string.not_set)),
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.primary,
                        )
                        Icon(
                            Icons.Filled.ExpandMore,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
                if (preset != null) {
                    TextButton(
                        onClick = { onImportPreset(preset) },
                        contentPadding = PaddingValues(horizontal = 0.dp),
                    ) {
                        Text(stringResource(R.string.presets_import_action, preset.rules.size))
                    }
                }
            }
        },
        trailing = { Switch(checked = true, onCheckedChange = { onToggle() }) },
    )
}

/** Lists the rules a preset would add, and asks before adding them. */
@Composable
private fun ImportPresetDialog(preset: BankPreset, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.presets_confirm_title, preset.displayName)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text(stringResource(R.string.presets_confirm_body), style = MaterialTheme.typography.bodyMedium)
                Spacer(Modifier.height(12.dp))
                preset.rules.forEach { rule ->
                    Text(
                        rule.description,
                        style = MaterialTheme.typography.bodyLarge,
                        modifier = Modifier.padding(vertical = 4.dp),
                    )
                }
            }
        },
        confirmButton = { TextButton(onClick = onConfirm) { Text(stringResource(R.string.presets_confirm_action)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) } },
    )
}

@Composable
private fun AvailableAppRow(
    app: InstalledApp,
    position: GroupPosition,
    onToggle: () -> Unit,
    onLongClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    CardListItem(
        modifier = modifier,
        position = position,
        onLongClick = onLongClick,
        leading = { AppIcon(app.packageName, size = 36.dp) },
        headline = { Text(app.label, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        trailing = { Switch(checked = false, onCheckedChange = { onToggle() }) },
    )
}

/** Picks the MoneyMatter account for one app. "Use default" clears the app's own choice. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AccountSheet(
    accounts: List<Account>,
    selectedId: String?,
    defaultId: String?,
    onSelect: (String?) -> Unit,
    onDismiss: () -> Unit,
) {
    val defaultName = accounts.nameOf(defaultId) ?: stringResource(R.string.not_set)
    ModalBottomSheet(onDismissRequest = onDismiss) {
        // Lazy and scrollable, so a long account list scrolls inside the sheet instead of running off the bottom.
        LazyColumn(contentPadding = PaddingValues(bottom = 24.dp)) {
            item {
                // Same start inset as the rows' text, so the title lines up with the options.
                Text(
                    stringResource(R.string.apps_account_title),
                    style = MaterialTheme.typography.titleLarge,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                )
            }
            item {
                AccountOption(
                    text = stringResource(R.string.apps_use_default, defaultName),
                    selected = selectedId == null,
                    onClick = { onSelect(null) },
                )
            }
            items(accounts) { acc ->
                AccountOption(text = acc.name, selected = selectedId == acc.id, onClick = { onSelect(acc.id) })
            }
        }
    }
}

@Composable
private fun AccountOption(text: String, selected: Boolean, onClick: () -> Unit) {
    ListItem(
        modifier = Modifier.clickable(onClick = onClick),
        headlineContent = { Text(text) },
        trailingContent = { RadioButton(selected = selected, onClick = null) },
    )
}
