package com.example.moneymatterconnector.ui.settings

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.AttachMoney
import androidx.compose.material.icons.filled.BatterySaver
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Dns
import androidx.compose.material.icons.filled.FactCheck
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Science
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.moneymatterconnector.R
import com.example.moneymatterconnector.data.ReviewMode
import com.example.moneymatterconnector.net.Account
import com.example.moneymatterconnector.ui.AppViewModel
import com.example.moneymatterconnector.ui.components.SectionTitle
import com.example.moneymatterconnector.ui.components.TopLevelScaffold
import com.example.moneymatterconnector.ui.components.listContentPadding
import com.example.moneymatterconnector.ui.components.rememberResumeKey
import com.example.moneymatterconnector.ui.components.reviewModeLabel
import com.example.moneymatterconnector.ui.components.rowColors

private enum class SettingsDialog { DEFAULT_ACCOUNT, REVIEW_MODE, CURRENCY, DEDUP }

/** Settings values, read from storage. Re-read when a setting changes or the screen comes back. */
private class SettingsSnapshot(
    val serverUrl: String,
    val accounts: List<Account>,
    val defaultAccountId: String?,
    val hasClaude: Boolean,
    val claudeModel: String,
    val reviewMode: ReviewMode,
    val currency: String,
    val dedupMinutes: Int,
)

/**
 * The settings list. Grouped rows show the current value under each title. Server and Claude open their own
 * pages; the small choices (default account, review mode, currency, duplicate window) open a dialog.
 */
@OptIn(ExperimentalFoundationApi::class, ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    vm: AppViewModel = hiltViewModel(),
    onOpenServer: () -> Unit,
    onOpenClaude: () -> Unit,
    onOpenSimulate: () -> Unit,
) {
    val s by vm.settings.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val resume = rememberResumeKey()
    var version by remember { mutableIntStateOf(0) }
    val snap = remember(resume, version) {
        SettingsSnapshot(
            serverUrl = s.serverUrl,
            accounts = s.accounts,
            defaultAccountId = s.defaultAccountId,
            hasClaude = s.hasClaude,
            claudeModel = s.claudeModel,
            reviewMode = s.reviewMode,
            currency = s.defaultCurrency,
            dedupMinutes = s.dedupMinutes,
        )
    }
    val listening = remember(resume) { vm.listenerEnabled() }
    val batteryOk = remember(resume) { vm.batteryUnrestricted() }
    val appVersion = remember(context) { runCatching { context.packageManager.getPackageInfo(context.packageName, 0).versionName }.getOrNull().orEmpty() }
    var dialog by remember { mutableStateOf<SettingsDialog?>(null) }

    val defaultAccountName = snap.accounts.firstOrNull { it.id == snap.defaultAccountId }?.name
    val notSet = stringResource(R.string.not_set)

    when (dialog) {
        SettingsDialog.DEFAULT_ACCOUNT -> ChoiceDialog(
            title = stringResource(R.string.settings_dialog_default_account),
            // An account with no name would show as an empty row, so fall back to its id.
            options = snap.accounts.map { it.id as String? to it.name.ifBlank { it.id } },
            selected = snap.defaultAccountId,
            onSelect = {
                vm.setDefaultAccount(it)
                version++
                dialog = null
            },
            onDismiss = { dialog = null },
        )
        SettingsDialog.REVIEW_MODE -> ChoiceDialog(
            title = stringResource(R.string.settings_dialog_review),
            options = ReviewMode.entries.map { it to reviewModeLabel(it) },
            selected = snap.reviewMode,
            onSelect = {
                vm.setReviewMode(it)
                version++
                dialog = null
            },
            onDismiss = { dialog = null },
        )
        SettingsDialog.CURRENCY -> TextInputDialog(
            title = stringResource(R.string.settings_dialog_currency),
            label = stringResource(R.string.settings_currency),
            initial = snap.currency,
            keyboardType = KeyboardType.Ascii,
            onConfirm = {
                if (it.isNotBlank()) vm.setDefaultCurrency(it)
                version++
                dialog = null
            },
            onDismiss = { dialog = null },
        )
        SettingsDialog.DEDUP -> TextInputDialog(
            title = stringResource(R.string.settings_dialog_dedup),
            label = stringResource(R.string.settings_dedup_label),
            initial = snap.dedupMinutes.toString(),
            keyboardType = KeyboardType.Number,
            onConfirm = {
                vm.setDedupMinutes(it.filter(Char::isDigit).toIntOrNull() ?: 5)
                version++
                dialog = null
            },
            onDismiss = { dialog = null },
        )
        null -> Unit
    }

    TopLevelScaffold(title = stringResource(R.string.tab_settings)) { padding ->
        LazyColumn(
            contentPadding = listContentPadding(padding, extraBottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            item { SectionTitle(stringResource(R.string.settings_group_account)) }
            item {
                SettingsRow(
                    icon = Icons.Filled.Dns,
                    title = stringResource(R.string.settings_server),
                    supporting = when {
                        snap.serverUrl.isBlank() -> notSet
                        snap.accounts.isNotEmpty() -> stringResource(R.string.settings_server_connected, snap.serverUrl)
                        else -> snap.serverUrl
                    },
                    onClick = onOpenServer,
                )
            }
            item {
                SettingsRow(
                    icon = Icons.Filled.AccountBalanceWallet,
                    title = stringResource(R.string.settings_default_account),
                    supporting = if (snap.accounts.isEmpty()) stringResource(R.string.settings_load_accounts_first)
                    else defaultAccountName ?: notSet,
                    onClick = if (snap.accounts.isEmpty()) null else ({ dialog = SettingsDialog.DEFAULT_ACCOUNT }),
                )
            }

            item { SectionTitle(stringResource(R.string.settings_group_classification)) }
            item {
                SettingsRow(
                    icon = Icons.Filled.Key,
                    title = stringResource(R.string.settings_claude),
                    supporting = if (snap.hasClaude) stringResource(R.string.settings_claude_key_set, snap.claudeModel) else notSet,
                    onClick = onOpenClaude,
                )
            }
            item {
                SettingsRow(
                    icon = Icons.Filled.FactCheck,
                    title = stringResource(R.string.settings_review_mode),
                    supporting = reviewModeLabel(snap.reviewMode),
                    onClick = { dialog = SettingsDialog.REVIEW_MODE },
                )
            }

            item { SectionTitle(stringResource(R.string.settings_group_behaviour)) }
            item {
                SettingsRow(
                    icon = Icons.Filled.AttachMoney,
                    title = stringResource(R.string.settings_currency),
                    supporting = snap.currency,
                    onClick = { dialog = SettingsDialog.CURRENCY },
                )
            }
            item {
                SettingsRow(
                    icon = Icons.Filled.ContentCopy,
                    title = stringResource(R.string.settings_duplicate_window),
                    supporting = stringResource(R.string.settings_duplicate_minutes, snap.dedupMinutes),
                    onClick = { dialog = SettingsDialog.DEDUP },
                )
            }

            item { SectionTitle(stringResource(R.string.settings_group_system)) }
            item {
                SettingsRow(
                    icon = Icons.Filled.Notifications,
                    title = stringResource(R.string.settings_notification_access),
                    supporting = stringResource(
                        if (listening) R.string.settings_allowed else R.string.settings_not_allowed,
                    ),
                    onClick = { context.startActivity(vm.listenerSettingsIntent()) },
                )
            }
            item {
                SettingsRow(
                    icon = Icons.Filled.BatterySaver,
                    title = stringResource(R.string.settings_battery),
                    supporting = stringResource(
                        if (batteryOk) R.string.settings_battery_unrestricted else R.string.settings_battery_restricted,
                    ),
                    onClick = { context.startActivity(vm.batteryIntent()) },
                )
            }

            item { SectionTitle(stringResource(R.string.settings_group_tools)) }
            item {
                SettingsRow(
                    icon = Icons.Filled.Science,
                    title = stringResource(R.string.settings_simulate),
                    supporting = stringResource(R.string.settings_simulate_supporting),
                    onClick = onOpenSimulate,
                )
            }

            item { SectionTitle(stringResource(R.string.settings_group_about)) }
            item {
                SettingsRow(
                    icon = Icons.Filled.Info,
                    title = stringResource(R.string.settings_app_version),
                    supporting = appVersion.ifBlank { notSet },
                    onClick = null,
                )
            }
        }
    }
}

/** One settings row: a leading icon, the setting's name, and its current value underneath. */
@Composable
private fun SettingsRow(
    icon: ImageVector,
    title: String,
    supporting: String,
    onClick: (() -> Unit)?,
) {
    ListItem(
        modifier = Modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.medium)
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier),
        colors = rowColors(),
        leadingContent = { Icon(icon, contentDescription = null) },
        headlineContent = { Text(title) },
        supportingContent = { Text(supporting, maxLines = 2) },
    )
}

@Composable
private fun <T> ChoiceDialog(
    title: String,
    options: List<Pair<T, String>>,
    selected: T?,
    onSelect: (T) -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            // Scrolls when there are many accounts, so the dialog never fills the whole screen.
            LazyColumn(Modifier.heightIn(max = 360.dp)) {
                items(options) { (value, label) ->
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .heightIn(min = 56.dp)
                            .selectable(
                                selected = selected == value,
                                onClick = { onSelect(value) },
                                role = Role.RadioButton,
                            ),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(selected = selected == value, onClick = null)
                        Text(
                            label,
                            style = MaterialTheme.typography.bodyLarge,
                            modifier = Modifier.padding(start = 8.dp),
                        )
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) } },
    )
}

@Composable
private fun TextInputDialog(
    title: String,
    label: String,
    initial: String,
    keyboardType: KeyboardType,
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var text by remember { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            OutlinedTextField(
                value = text,
                onValueChange = { text = it },
                label = { Text(label) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = keyboardType),
            )
        },
        confirmButton = { TextButton(onClick = { onConfirm(text.trim()) }) { Text(stringResource(R.string.action_save)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) } },
    )
}
