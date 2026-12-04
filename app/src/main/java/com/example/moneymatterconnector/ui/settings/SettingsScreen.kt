package com.example.moneymatterconnector.ui.settings

import com.example.moneymatterconnector.ui.components.CardListItem
import com.example.moneymatterconnector.ui.components.DestinationIcon
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.AttachMoney
import androidx.compose.material.icons.filled.Backup
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.BatterySaver
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.FactCheck
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Science
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.moneymatterconnector.R
import com.example.moneymatterconnector.data.ReviewMode
import com.example.moneymatterconnector.data.repository.ServerStatus
import com.example.moneymatterconnector.security.AppLockMode
import com.example.moneymatterconnector.ui.components.SectionTitle
import com.example.moneymatterconnector.ui.components.TopLevelScaffold
import com.example.moneymatterconnector.ui.components.listContentPadding
import com.example.moneymatterconnector.ui.components.nameOf
import com.example.moneymatterconnector.ui.components.rememberResumeKey
import com.example.moneymatterconnector.ui.components.reviewModeLabel
import com.example.moneymatterconnector.ui.lock.AppLockViewModel
import com.example.moneymatterconnector.ui.lock.label

private enum class SettingsDialog { DEFAULT_ACCOUNT, REVIEW_MODE, CURRENCY, DEDUP }

/** Project page opened from the About section. */
private const val SOURCE_URL = "https://github.com/georgemihaila/moneymatter-connector"

/**
 * The settings list. Grouped rows show the current value under each title. Destination and Claude open their own
 * pages; the small choices (default account, review mode, currency, duplicate window) open a dialog.
 */
@Composable
fun SettingsScreen(
    vm: SettingsViewModel = hiltViewModel(),
    lockVm: AppLockViewModel = hiltViewModel(),
    onOpenDestinations: () -> Unit,
    onOpenClaude: () -> Unit,
    onOpenSimulate: () -> Unit,
    onOpenBackup: () -> Unit,
    onOpenAppLock: () -> Unit,
    onOpenSetup: () -> Unit,
) {
    val state by vm.uiState.collectAsStateWithLifecycle()
    val lockState by lockVm.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val resume = rememberResumeKey()
    LaunchedEffect(resume) { vm.onResume() }
    val appVersion = remember(context) { runCatching { context.packageManager.getPackageInfo(context.packageName, 0).versionName }.getOrNull().orEmpty() }

    SettingsContent(
        state = state,
        appVersion = appVersion,
        appLockMode = lockState.mode,
        onOpenDestinations = onOpenDestinations,
        onOpenClaude = onOpenClaude,
        onOpenSimulate = onOpenSimulate,
        onOpenBackup = onOpenBackup,
        onOpenAppLock = onOpenAppLock,
        onOpenSetup = onOpenSetup,
        onSetDefaultAccount = vm::setDefaultAccount,
        onSetReviewMode = vm::setReviewMode,
        onSetCurrency = vm::setDefaultCurrency,
        onSetDedupMinutes = vm::setDedupMinutes,
        onOpenListenerSettings = { context.startActivity(vm.listenerSettingsIntent()) },
        onOpenBatterySettings = { context.startActivity(vm.batteryIntent()) },
    )
}

/** The stateless settings list. Small choices open a dialog here; the values are changed through the callbacks. */
@OptIn(ExperimentalFoundationApi::class, ExperimentalMaterial3Api::class)
@Composable
fun SettingsContent(
    state: SettingsUiState,
    appVersion: String,
    appLockMode: AppLockMode,
    onOpenDestinations: () -> Unit,
    onOpenClaude: () -> Unit,
    onOpenSimulate: () -> Unit,
    onOpenBackup: () -> Unit,
    onOpenAppLock: () -> Unit,
    onOpenSetup: () -> Unit,
    onSetDefaultAccount: (String?) -> Unit,
    onSetReviewMode: (ReviewMode) -> Unit,
    onSetCurrency: (String) -> Unit,
    onSetDedupMinutes: (Int) -> Unit,
    onOpenListenerSettings: () -> Unit,
    onOpenBatterySettings: () -> Unit,
) {
    var dialog by remember { mutableStateOf<SettingsDialog?>(null) }
    val defaultAccountName = state.accounts.nameOf(state.defaultAccountId)
    val notSet = stringResource(R.string.not_set)
    val uriHandler = LocalUriHandler.current

    when (dialog) {
        SettingsDialog.DEFAULT_ACCOUNT -> ChoiceDialog(
            title = stringResource(R.string.settings_dialog_default_account),
            // An account with no name would show as an empty row, so fall back to its id.
            options = state.accounts.map { it.id as String? to it.name.ifBlank { it.id } },
            selected = state.defaultAccountId,
            onSelect = {
                onSetDefaultAccount(it)
                dialog = null
            },
            onDismiss = { dialog = null },
        )
        SettingsDialog.REVIEW_MODE -> ChoiceDialog(
            title = stringResource(R.string.settings_dialog_review),
            options = ReviewMode.entries.map { it to reviewModeLabel(it) },
            selected = state.reviewMode,
            onSelect = {
                onSetReviewMode(it)
                dialog = null
            },
            onDismiss = { dialog = null },
        )
        SettingsDialog.CURRENCY -> TextInputDialog(
            title = stringResource(R.string.settings_dialog_currency),
            label = stringResource(R.string.settings_currency),
            initial = state.currency,
            keyboardType = KeyboardType.Ascii,
            onConfirm = {
                if (it.isNotBlank()) onSetCurrency(it)
                dialog = null
            },
            onDismiss = { dialog = null },
        )
        SettingsDialog.DEDUP -> TextInputDialog(
            title = stringResource(R.string.settings_dialog_dedup),
            label = stringResource(R.string.settings_dedup_label),
            initial = state.dedupMinutes.toString(),
            keyboardType = KeyboardType.Number,
            supporting = stringResource(R.string.settings_dedup_hint),
            onConfirm = {
                onSetDedupMinutes(it.filter(Char::isDigit).toIntOrNull() ?: 5)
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
                    leading = { DestinationIcon(state.destinationType, size = 32.dp) },
                    title = stringResource(R.string.settings_destination),
                    supporting = destinationSummary(state),
                    onClick = onOpenDestinations,
                )
            }
            if (state.showDefaultAccount) item {
                SettingsRow(
                    icon = Icons.Filled.AccountBalanceWallet,
                    title = stringResource(R.string.settings_default_account),
                    supporting = if (state.accounts.isEmpty()) stringResource(R.string.settings_load_accounts_first)
                    else defaultAccountName ?: notSet,
                    onClick = if (state.accounts.isEmpty()) null else ({ dialog = SettingsDialog.DEFAULT_ACCOUNT }),
                )
            }

            item { SectionTitle(stringResource(R.string.settings_group_classification)) }
            item {
                SettingsRow(
                    icon = Icons.Filled.Key,
                    title = stringResource(R.string.settings_claude),
                    supporting = if (state.hasClaude) stringResource(R.string.settings_claude_key_set, state.claudeModel) else notSet,
                    onClick = onOpenClaude,
                )
            }
            item {
                SettingsRow(
                    icon = Icons.Filled.FactCheck,
                    title = stringResource(R.string.settings_review_mode),
                    supporting = reviewModeLabel(state.reviewMode),
                    onClick = { dialog = SettingsDialog.REVIEW_MODE },
                )
            }

            item { SectionTitle(stringResource(R.string.settings_group_behaviour)) }
            item {
                SettingsRow(
                    icon = Icons.Filled.AttachMoney,
                    title = stringResource(R.string.settings_currency),
                    supporting = state.currency,
                    onClick = { dialog = SettingsDialog.CURRENCY },
                )
            }
            item {
                SettingsRow(
                    icon = Icons.Filled.ContentCopy,
                    title = stringResource(R.string.settings_duplicate_window),
                    supporting = stringResource(R.string.settings_duplicate_minutes, state.dedupMinutes),
                    onClick = { dialog = SettingsDialog.DEDUP },
                )
            }

            item { SectionTitle(stringResource(R.string.settings_group_system)) }
            item {
                SettingsRow(
                    icon = Icons.Filled.Lock,
                    title = stringResource(R.string.app_lock_title),
                    supporting = appLockMode.label(),
                    onClick = onOpenAppLock,
                )
            }
            item {
                SettingsRow(
                    icon = Icons.Filled.Notifications,
                    title = stringResource(R.string.settings_notification_access),
                    supporting = stringResource(
                        if (state.listening) R.string.settings_allowed else R.string.settings_not_allowed,
                    ),
                    onClick = onOpenListenerSettings,
                )
            }
            item {
                SettingsRow(
                    icon = Icons.Filled.BatterySaver,
                    title = stringResource(R.string.settings_battery),
                    supporting = stringResource(
                        if (state.batteryOk) R.string.settings_battery_unrestricted else R.string.settings_battery_restricted,
                    ),
                    onClick = onOpenBatterySettings,
                )
            }

            item { SectionTitle(stringResource(R.string.settings_group_tools)) }
            item {
                SettingsRow(
                    icon = Icons.Filled.PlayArrow,
                    title = stringResource(R.string.setup_run_again),
                    supporting = stringResource(R.string.setup_run_again_supporting),
                    onClick = onOpenSetup,
                )
            }
            item {
                SettingsRow(
                    icon = Icons.Filled.Science,
                    title = stringResource(R.string.settings_simulate),
                    supporting = stringResource(R.string.settings_simulate_supporting),
                    onClick = onOpenSimulate,
                )
            }

            item { SectionTitle(stringResource(R.string.settings_group_data)) }
            item {
                SettingsRow(
                    icon = Icons.Filled.Backup,
                    title = stringResource(R.string.settings_backup),
                    supporting = stringResource(R.string.settings_backup_supporting),
                    onClick = onOpenBackup,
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
            item {
                SettingsRow(
                    icon = Icons.Filled.Code,
                    title = stringResource(R.string.settings_source_code),
                    supporting = SOURCE_URL.removePrefix("https://"),
                    onClick = { uriHandler.openUri(SOURCE_URL) },
                )
            }
        }
    }
}

/** The Destination row's second line: the active destination's name, with its last known status. */
@Composable
private fun destinationSummary(state: SettingsUiState): String {
    val name = state.destinationName
    if (!state.destinationConfigured) return stringResource(R.string.home_server_not_set_up, name)
    return when (state.destinationStatus) {
        ServerStatus.Unknown, ServerStatus.NotSetUp -> name
        ServerStatus.Connected -> stringResource(R.string.home_server_connected, name)
        is ServerStatus.Unreachable -> stringResource(R.string.home_server_unreachable, name)
        is ServerStatus.Rejected -> stringResource(R.string.home_server_rejected, name)
    }
}

/** One settings row: a leading icon, the setting's name, and its current value underneath. */
@Composable
private fun SettingsRow(
    icon: ImageVector,
    title: String,
    supporting: String,
    onClick: (() -> Unit)?,
) = SettingsRow(
    leading = { Icon(icon, contentDescription = null) },
    title = title,
    supporting = supporting,
    onClick = onClick,
)

/** The same row with any leading content, such as a destination's icon. */
@Composable
private fun SettingsRow(
    leading: @Composable () -> Unit,
    title: String,
    supporting: String,
    onClick: (() -> Unit)?,
) {
    CardListItem(
        modifier = Modifier,
        onClick = onClick,
        leading = leading,
        headline = { Text(title) },
        supporting = { Text(supporting, maxLines = 2) },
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
    supporting: String? = null,
) {
    var text by remember { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column {
                if (supporting != null) {
                    Text(supporting, style = MaterialTheme.typography.bodyMedium)
                    Spacer(Modifier.height(12.dp))
                }
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it },
                    label = { Text(label) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = keyboardType),
                )
            }
        },
        confirmButton = { TextButton(onClick = { onConfirm(text.trim()) }) { Text(stringResource(R.string.action_save)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) } },
    )
}
