package com.example.bankingconnector.ui.settings

import com.example.bankingconnector.ui.components.CardListItem
import com.example.bankingconnector.ui.components.GroupPosition
import com.example.bankingconnector.ui.components.groupedItems
import com.example.bankingconnector.ui.components.groupGap
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material3.Switch
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextOverflow
import com.example.bankingconnector.ui.components.DestinationIcon
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.Arrangement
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
import com.example.bankingconnector.R
import com.example.bankingconnector.data.ReviewMode
import com.example.bankingconnector.data.ThemeMode
import androidx.compose.material.icons.filled.DarkMode
import com.example.bankingconnector.data.repository.ServerStatus
import com.example.bankingconnector.security.AppLockMode
import com.example.bankingconnector.ui.components.SectionTitle
import com.example.bankingconnector.ui.components.TopLevelScaffold
import com.example.bankingconnector.ui.components.listContentPadding
import com.example.bankingconnector.ui.components.nameOf
import com.example.bankingconnector.ui.components.rememberResumeKey
import com.example.bankingconnector.ui.components.reviewModeLabel
import com.example.bankingconnector.ui.lock.AppLockViewModel
import com.example.bankingconnector.ui.lock.label

private enum class SettingsDialog { DEFAULT_ACCOUNT, REVIEW_MODE, CURRENCY, DEDUP, THEME }

/** Project page opened from the About section. */
private const val SOURCE_URL = "https://github.com/georgemihaila/banking-connector"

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
        onRefreshAccounts = vm::refreshAccounts,
        onSetWallpaperColors = vm::setWallpaperColors,
        onSetThemeMode = vm::setThemeMode,
        onOpenListenerSettings = { context.startActivity(vm.listenerSettingsIntent()) },
        onOpenBatterySettings = { context.startActivity(vm.batteryIntent()) },
    )
}

/** One row of the settings list: its title, the current value on the right, and what a tap does. */
private class SettingsRowSpec(
    val title: String,
    val icon: ImageVector? = null,
    val supporting: String? = null,
    val value: String? = null,
    val leading: (@Composable () -> Unit)? = null,
    /** Set for a switch row: the switch's state and the change it asks for. */
    val toggle: Pair<Boolean, (Boolean) -> Unit>? = null,
    /** Set for a row that opens something; it gets a chevron. */
    val onClick: (() -> Unit)? = null,
)

/** A titled group of rows. Its rows share one container, so the group reads as one block. */
private class SettingsSectionSpec(val title: String, val rows: List<SettingsRowSpec>)

/**
 * The stateless settings list, in groups. The current value sits on the right of each row; rows that open something
 * have a chevron. Destination and Claude open their own pages; the small choices open a dialog here. The values are
 * changed through the callbacks.
 */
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
    /** Re-reads the accounts before the default-account picker opens, so archived ones are not offered. */
    onRefreshAccounts: () -> Unit = {},
    onSetWallpaperColors: (Boolean) -> Unit,
    onSetThemeMode: (ThemeMode) -> Unit,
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
        SettingsDialog.THEME -> ChoiceDialog(
            title = stringResource(R.string.settings_theme),
            options = ThemeMode.entries.map { it to themeModeLabel(it) },
            selected = state.themeMode,
            onSelect = {
                onSetThemeMode(it)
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

    val sections = listOf(
        SettingsSectionSpec(
            stringResource(R.string.settings_group_appearance),
            listOf(
                SettingsRowSpec(
                    title = stringResource(R.string.settings_theme),
                    icon = Icons.Filled.DarkMode,
                    value = themeModeLabel(state.themeMode),
                    onClick = { dialog = SettingsDialog.THEME },
                ),
                SettingsRowSpec(
                    title = stringResource(R.string.settings_wallpaper_colors),
                    icon = Icons.Filled.Palette,
                    supporting = stringResource(R.string.settings_wallpaper_colors_supporting),
                    toggle = state.wallpaperColors to onSetWallpaperColors,
                ),
            ),
        ),
        SettingsSectionSpec(
            stringResource(R.string.settings_group_account),
            buildList {
                add(
                    SettingsRowSpec(
                        title = stringResource(R.string.settings_destination),
                        supporting = destinationSummary(state),
                        value = state.destinationName,
                        leading = { DestinationIcon(state.destinationType, size = 32.dp) },
                        onClick = onOpenDestinations,
                    ),
                )
                if (state.showDefaultAccount) add(
                    SettingsRowSpec(
                        title = stringResource(R.string.settings_default_account),
                        icon = Icons.Filled.AccountBalanceWallet,
                        supporting = if (state.accounts.isEmpty()) stringResource(R.string.settings_load_accounts_first) else null,
                        value = if (state.accounts.isEmpty()) null else defaultAccountName ?: notSet,
                        onClick = if (state.accounts.isEmpty()) null else ({
                            onRefreshAccounts()
                            dialog = SettingsDialog.DEFAULT_ACCOUNT
                        }),
                    ),
                )
            },
        ),
        SettingsSectionSpec(
            stringResource(R.string.settings_group_classification),
            listOf(
                SettingsRowSpec(
                    title = stringResource(R.string.settings_claude),
                    icon = Icons.Filled.Key,
                    value = if (state.hasClaude) state.claudeModel else notSet,
                    onClick = onOpenClaude,
                ),
                SettingsRowSpec(
                    title = stringResource(R.string.settings_review_mode),
                    icon = Icons.Filled.FactCheck,
                    value = reviewModeLabel(state.reviewMode),
                    onClick = { dialog = SettingsDialog.REVIEW_MODE },
                ),
            ),
        ),
        SettingsSectionSpec(
            stringResource(R.string.settings_group_behaviour),
            listOf(
                SettingsRowSpec(
                    title = stringResource(R.string.settings_currency),
                    icon = Icons.Filled.AttachMoney,
                    value = state.currency,
                    onClick = { dialog = SettingsDialog.CURRENCY },
                ),
                SettingsRowSpec(
                    title = stringResource(R.string.settings_duplicate_window),
                    icon = Icons.Filled.ContentCopy,
                    value = stringResource(R.string.settings_duplicate_minutes, state.dedupMinutes),
                    onClick = { dialog = SettingsDialog.DEDUP },
                ),
            ),
        ),
        SettingsSectionSpec(
            stringResource(R.string.settings_group_system),
            listOf(
                SettingsRowSpec(
                    title = stringResource(R.string.app_lock_title),
                    icon = Icons.Filled.Lock,
                    value = appLockMode.label(),
                    onClick = onOpenAppLock,
                ),
                SettingsRowSpec(
                    title = stringResource(R.string.settings_notification_access),
                    icon = Icons.Filled.Notifications,
                    value = stringResource(if (state.listening) R.string.settings_allowed else R.string.settings_not_allowed),
                    onClick = onOpenListenerSettings,
                ),
                SettingsRowSpec(
                    title = stringResource(R.string.settings_battery),
                    icon = Icons.Filled.BatterySaver,
                    value = stringResource(
                        if (state.batteryOk) R.string.settings_battery_unrestricted else R.string.settings_battery_restricted,
                    ),
                    onClick = onOpenBatterySettings,
                ),
            ),
        ),
        SettingsSectionSpec(
            stringResource(R.string.settings_group_tools),
            listOf(
                SettingsRowSpec(
                    title = stringResource(R.string.setup_run_again),
                    icon = Icons.Filled.PlayArrow,
                    supporting = stringResource(R.string.setup_run_again_supporting),
                    onClick = onOpenSetup,
                ),
                SettingsRowSpec(
                    title = stringResource(R.string.settings_simulate),
                    icon = Icons.Filled.Science,
                    supporting = stringResource(R.string.settings_simulate_supporting),
                    onClick = onOpenSimulate,
                ),
            ),
        ),
        SettingsSectionSpec(
            stringResource(R.string.settings_group_data),
            listOf(
                SettingsRowSpec(
                    title = stringResource(R.string.settings_backup),
                    icon = Icons.Filled.Backup,
                    supporting = stringResource(R.string.settings_backup_supporting),
                    onClick = onOpenBackup,
                ),
            ),
        ),
        SettingsSectionSpec(
            stringResource(R.string.settings_group_about),
            listOf(
                SettingsRowSpec(
                    title = stringResource(R.string.settings_app_version),
                    icon = Icons.Filled.Info,
                    value = appVersion.ifBlank { notSet },
                ),
                SettingsRowSpec(
                    title = stringResource(R.string.settings_source_code),
                    icon = Icons.Filled.Code,
                    value = SOURCE_URL.removePrefix("https://"),
                    onClick = { uriHandler.openUri(SOURCE_URL) },
                ),
            ),
        ),
    )

    TopLevelScaffold(title = stringResource(R.string.tab_settings)) { padding ->
        LazyColumn(contentPadding = listContentPadding(padding, extraBottom = 24.dp)) {
            sections.forEach { section ->
                item(key = "title-${section.title}") { SectionTitle(section.title) }
                groupedItems(section.rows, key = { it.title }) { row, position ->
                    SettingsRowItem(row, position)
                }
            }
            item {
                AppFooter(appVersion = appVersion, modifier = Modifier.padding(top = 32.dp))
            }
        }
    }
}

/** The name of a theme choice, as shown in the Theme row and its dialog. */
@Composable
private fun themeModeLabel(mode: ThemeMode): String = stringResource(
    when (mode) {
        ThemeMode.SYSTEM -> R.string.settings_theme_system
        ThemeMode.LIGHT -> R.string.settings_theme_light
        ThemeMode.DARK -> R.string.settings_theme_dark
        ThemeMode.OLED -> R.string.settings_theme_oled
    },
)

/** The app's logo, name and version, at the foot of the settings list. */
@Composable
private fun AppFooter(appVersion: String, modifier: Modifier = Modifier) {
    Column(modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        Image(
            painter = painterResource(R.drawable.app_logo),
            contentDescription = null,
            modifier = Modifier.size(56.dp),
        )
        Spacer(Modifier.height(8.dp))
        Text(stringResource(R.string.app_name), style = MaterialTheme.typography.titleSmall)
        if (appVersion.isNotBlank()) {
            Text(
                stringResource(R.string.settings_version_line, appVersion),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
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

/** One settings row: the value on the right, then a switch or a chevron for rows that do something. */
@Composable
private fun SettingsRowItem(row: SettingsRowSpec, position: GroupPosition) {
    CardListItem(
        modifier = Modifier.groupGap(position),
        position = position,
        onClick = row.onClick,
        leading = row.leading ?: row.icon?.let { icon -> { Icon(icon, contentDescription = null) } },
        headline = { Text(row.title) },
        supporting = row.supporting?.let { text -> { Text(text, maxLines = 2) } },
        trailing = {
            val toggle = row.toggle
            Row(verticalAlignment = Alignment.CenterVertically) {
                row.value?.let { value ->
                    Text(
                        value,
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.widthIn(max = 160.dp),
                    )
                }
                if (toggle != null) {
                    Switch(checked = toggle.first, onCheckedChange = toggle.second)
                } else if (row.onClick != null) {
                    Icon(
                        Icons.AutoMirrored.Filled.KeyboardArrowRight,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        },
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
