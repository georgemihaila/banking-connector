package com.example.bankingconnector.ui.setup

import androidx.annotation.StringRes
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.bankingconnector.R
import com.example.bankingconnector.data.repository.InstalledApp
import com.example.bankingconnector.destination.DestinationType
import com.example.bankingconnector.net.ClaudeKeyProblem
import com.example.bankingconnector.domain.presets.BankPreset
import com.example.bankingconnector.domain.presets.BankPresets
import com.example.bankingconnector.security.AppLockMode
import com.example.bankingconnector.ui.PermissionState
import com.example.bankingconnector.ui.components.AppIcon
import com.example.bankingconnector.ui.components.CardListItem
import com.example.bankingconnector.ui.components.DestinationIcon
import com.example.bankingconnector.ui.components.MutedText
import com.example.bankingconnector.ui.components.PasswordField
import com.example.bankingconnector.ui.components.StatusPill
import com.example.bankingconnector.ui.components.Tone
import com.example.bankingconnector.ui.lock.AppLockSetupContent
import com.example.bankingconnector.ui.lock.label

/** The welcome screen: what the app does, then the two ways in. */
@Composable
fun WelcomeStep(
    painter: Painter,
    onStart: () -> Unit,
    onRestore: () -> Unit,
) {
    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .navigationBarsPadding()
            .padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Spacer(Modifier.height(24.dp))
        Image(painter = painter, contentDescription = null, modifier = Modifier.size(88.dp))
        Text(
            stringResource(R.string.app_name),
            style = MaterialTheme.typography.headlineMedium,
            textAlign = TextAlign.Center,
        )
        Text(stringResource(R.string.setup_welcome_body), style = MaterialTheme.typography.bodyLarge)
        Spacer(Modifier.height(8.dp))
        Button(onClick = onStart, modifier = Modifier.fillMaxWidth()) {
            Text(stringResource(R.string.setup_get_started))
        }
        OutlinedButton(onClick = onRestore, modifier = Modifier.fillMaxWidth()) {
            Text(stringResource(R.string.setup_restore))
        }
    }
}

/** Picks the destination transactions go to. Each row opens that destination's own settings page. */
@Composable
fun DestinationStep(destinations: List<SetupDestination>, onPick: (DestinationType) -> Unit) {
    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item {
            StepHeading(
                title = stringResource(R.string.setup_destination_title),
                body = stringResource(R.string.setup_destination_body),
            )
        }
        items(destinations, key = { it.type.name }) { row ->
            CardListItem(
                leading = { DestinationIcon(row.type) },
                headline = { Text(row.name) },
                supporting = {
                    Text(
                        stringResource(destinationDescription(row.type)),
                        style = MaterialTheme.typography.bodySmall,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
                trailing = {
                    StatusPill(
                        stringResource(if (row.configured) R.string.destinations_configured else R.string.destinations_not_set_up),
                        tone = if (row.configured) Tone.SUCCESS else Tone.NEUTRAL,
                    )
                },
                onClick = { onPick(row.type) },
            )
        }
    }
}

@StringRes
private fun destinationDescription(type: DestinationType): Int = when (type) {
    DestinationType.MONEYMATTER -> R.string.setup_destination_desc_moneymatter
    DestinationType.YNAB -> R.string.setup_destination_desc_ynab
    DestinationType.ACTUAL -> R.string.setup_destination_desc_actual
    DestinationType.FIREFLY -> R.string.setup_destination_desc_firefly
    DestinationType.LUNCH_MONEY -> R.string.setup_destination_desc_lunch_money
    DestinationType.GOOGLE_SHEETS -> R.string.setup_destination_desc_google_sheets
    DestinationType.NOTION -> R.string.setup_destination_desc_notion
    DestinationType.CSV -> R.string.setup_destination_desc_csv
    DestinationType.WEBHOOK -> R.string.setup_destination_desc_webhook
}

/** The permissions the app asks for, each with its status and a button to grant it. Only notification access is required. */
@Composable
fun PermissionsStep(
    permissions: PermissionState,
    onOpenListenerSettings: () -> Unit,
    onRequestNotifications: () -> Unit,
    onOpenBatterySettings: () -> Unit,
    onRequestLocation: () -> Unit,
    onOpenAppSettings: () -> Unit,
) {
    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        StepHeading(
            title = stringResource(R.string.setup_permissions_title),
            body = stringResource(R.string.setup_permissions_body),
        )
        PermissionRow(
            title = stringResource(R.string.perm_listener_title),
            why = stringResource(R.string.setup_listener_required),
            required = true,
            granted = permissions.listener,
            grantLabel = stringResource(R.string.action_open_access_settings),
            onGrant = onOpenListenerSettings,
        )
        PermissionRow(
            title = stringResource(R.string.perm_notifications_title),
            why = stringResource(R.string.perm_notifications_why),
            required = false,
            granted = permissions.notifications,
            grantLabel = stringResource(R.string.action_allow),
            onGrant = onRequestNotifications,
        )
        PermissionRow(
            title = stringResource(R.string.perm_battery_title),
            why = stringResource(R.string.perm_battery_why),
            required = false,
            granted = permissions.battery,
            grantLabel = stringResource(R.string.action_allow_battery),
            onGrant = onOpenBatterySettings,
        )
        PermissionRow(
            title = stringResource(R.string.perm_location_title),
            why = stringResource(R.string.perm_location_why),
            required = false,
            granted = permissions.location,
            grantLabel = stringResource(R.string.action_allow_location),
            onGrant = onRequestLocation,
            secondaryLabel = stringResource(R.string.action_app_settings),
            onSecondary = onOpenAppSettings,
        )
        if (!permissions.listener) {
            MutedText(stringResource(R.string.setup_permissions_need_listener))
        }
    }
}

/** One permission: its status, why it is wanted, and the button to grant it. The button is hidden once it is granted. */
@Composable
private fun PermissionRow(
    title: String,
    why: String,
    required: Boolean,
    granted: Boolean,
    grantLabel: String,
    onGrant: () -> Unit,
    secondaryLabel: String? = null,
    onSecondary: (() -> Unit)? = null,
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Column(Modifier.weight(1f)) {
                    Text(title, style = MaterialTheme.typography.titleSmall)
                    Text(
                        stringResource(if (required) R.string.setup_required else R.string.setup_optional),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                StatusPill(
                    stringResource(if (granted) R.string.settings_allowed else R.string.settings_not_allowed),
                    tone = when {
                        granted -> Tone.SUCCESS
                        required -> Tone.WARNING
                        else -> Tone.NEUTRAL
                    },
                )
            }
            MutedText(why, style = MaterialTheme.typography.bodySmall)
            if (!granted) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = onGrant) { Text(grantLabel) }
                    if (secondaryLabel != null && onSecondary != null) {
                        TextButton(onClick = onSecondary) { Text(secondaryLabel) }
                    }
                }
            }
        }
    }
}

/**
 * Turns on the apps whose notifications are read. The installed list is read when the step opens. A monitored app with
 * a bank preset offers its default rules, after a confirmation.
 */
@Composable
fun AppsStep(
    state: SetupUiState,
    onSetAppEnabled: (InstalledApp, Boolean) -> Unit,
    onImportPreset: (BankPreset) -> Unit,
) {
    var presetFor by remember { mutableStateOf<BankPreset?>(null) }
    presetFor?.let { preset ->
        PresetConfirmDialog(
            preset = preset,
            onConfirm = {
                onImportPreset(preset)
                presetFor = null
            },
            onDismiss = { presetFor = null },
        )
    }

    val watched = state.monitored.filter { it.enabled }.map { it.packageName }.toSet()
    val installedPackages = state.installed.orEmpty().map { it.packageName }.toSet()
    // Installed apps, plus any monitored app the phone no longer lists, so it can still be turned off.
    // Alphabetical, so turning an app on does not move it in the list.
    val all = (
        state.installed.orEmpty() +
            state.monitored.filter { it.packageName !in installedPackages }.map { InstalledApp(it.packageName, it.label) }
        )
        .sortedBy { it.label.lowercase() }
    var query by rememberSaveable { mutableStateOf("") }
    val apps = if (query.isBlank()) {
        all
    } else {
        all.filter { it.label.contains(query, ignoreCase = true) || it.packageName.contains(query, ignoreCase = true) }
    }

    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item {
            StepHeading(
                title = stringResource(R.string.setup_apps_title),
                body = stringResource(R.string.setup_apps_body),
            )
        }
        item {
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                placeholder = { Text(stringResource(R.string.apps_search)) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
        }
        if (state.installed == null) {
            item {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                    Spacer(Modifier.size(12.dp))
                    Text(stringResource(R.string.apps_loading), style = MaterialTheme.typography.bodyMedium)
                }
            }
        }
        items(apps, key = { it.packageName }) { app ->
            val on = app.packageName in watched
            val preset = BankPresets.forPackage(app.packageName)
            CardListItem(
                leading = { AppIcon(app.packageName) },
                headline = { Text(app.label, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                supporting = {
                    Column {
                        Text(
                            app.packageName,
                            style = MaterialTheme.typography.bodySmall,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        if (on && preset != null) {
                            TextButton(
                                onClick = { presetFor = preset },
                                contentPadding = PaddingValues(horizontal = 0.dp),
                            ) {
                                Text(stringResource(R.string.presets_import_action, preset.rules.size))
                            }
                        }
                    }
                },
                trailing = { Switch(checked = on, onCheckedChange = { onSetAppEnabled(app, it) }) },
            )
        }
        item { MutedText(stringResource(R.string.setup_apps_hint)) }
    }
}

@Composable
private fun PresetConfirmDialog(preset: BankPreset, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.presets_confirm_title, preset.displayName)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text(stringResource(R.string.presets_confirm_body), style = MaterialTheme.typography.bodyMedium)
                Spacer(Modifier.height(12.dp))
                preset.rules.forEach { rule ->
                    Text(rule.description, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.padding(vertical = 4.dp))
                }
            }
        },
        confirmButton = { TextButton(onClick = onConfirm) { Text(stringResource(R.string.presets_confirm_action)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) } },
    )
}

/**
 * Optional: a Claude key for drafting rules. Save Key checks the key with Claude; a key that works is saved and the
 * wizard moves on. A refused key stays in the field with the reason. Next and Skip do not need a key.
 */
@Composable
fun ClaudeStep(keySet: Boolean, checking: Boolean, problem: ClaudeKeyProblem?, onSave: (String) -> Unit) {
    // Kept out of saved state on purpose: the key is not written into the instance state bundle.
    var draft by remember { mutableStateOf("") }
    var revealed by remember { mutableStateOf(false) }
    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        StepHeading(
            title = stringResource(R.string.setup_claude_title),
            body = stringResource(R.string.setup_claude_body),
        )
        if (keySet) {
            StatusPill(stringResource(R.string.setup_claude_saved), tone = Tone.SUCCESS)
        }
        PasswordField(
            value = draft,
            onValueChange = { draft = it },
            label = stringResource(R.string.settings_claude_key),
            visible = revealed,
            onToggleVisible = { revealed = !revealed },
            modifier = Modifier.fillMaxWidth(),
        )
        problem?.let {
            Text(
                stringResource(if (it == ClaudeKeyProblem.REJECTED) R.string.setup_claude_rejected else R.string.setup_claude_unreachable),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.error,
            )
        }
        Button(onClick = { onSave(draft) }, enabled = draft.isNotBlank() && !checking) {
            if (checking) {
                CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp, color = MaterialTheme.colorScheme.onPrimary)
                Spacer(Modifier.size(8.dp))
            }
            Text(stringResource(if (checking) R.string.settings_testing else R.string.setup_claude_save))
        }
    }
}

/**
 * Optional: the app lock. The lock's own Save turns it on and moves on, so the bottom bar offers Skip only. Once a
 * lock is on, this step only says so: a PIN is changed from Settings, where the current one is asked for.
 */
@Composable
fun ProtectStep(
    lockMode: AppLockMode,
    biometricAvailable: Boolean,
    onApply: (AppLockMode, String?) -> Unit,
) {
    Column(
        Modifier
            .fillMaxSize()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        StepHeading(
            title = stringResource(R.string.setup_protect_title),
            body = stringResource(R.string.setup_protect_body),
        )
        if (lockMode != AppLockMode.OFF) {
            StatusPill(lockMode.label(), tone = Tone.SUCCESS)
            MutedText(stringResource(R.string.setup_protect_already_on))
        } else {
            // No PIN is set while the lock is off, so the setup asks for a new one whenever a PIN mode is picked.
            AppLockSetupContent(
                initialMode = AppLockMode.OFF,
                hasPin = false,
                biometricAvailable = biometricAvailable,
                onConfirm = onApply,
                confirmOnPin = true,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

/** The summary of what the wizard set up. Items that are not set up are marked, and the last button leaves the wizard. */
@Composable
fun DoneStep(state: SetupUiState, onOpenApp: () -> Unit) {
    val watchedCount = state.monitored.count { it.enabled }
    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        StepHeading(
            title = stringResource(R.string.setup_done_title),
            body = stringResource(R.string.setup_done_body),
        )
        val destination = state.activeDestination
        SummaryRow(
            label = stringResource(R.string.setup_done_destination),
            value = destination?.name ?: stringResource(R.string.setup_done_not_set_up),
            ok = destination != null,
        )
        SummaryRow(
            label = stringResource(R.string.setup_done_notifications),
            value = stringResource(if (state.permissions.listener) R.string.settings_allowed else R.string.settings_not_allowed),
            ok = state.permissions.listener,
        )
        SummaryRow(
            label = stringResource(R.string.tab_apps),
            value = pluralStringResource(R.plurals.setup_done_apps, watchedCount, watchedCount),
            ok = watchedCount > 0,
        )
        SummaryRow(
            label = stringResource(R.string.setup_done_claude),
            value = stringResource(if (state.claudeKeySet) R.string.setup_claude_saved else R.string.not_set),
            ok = state.claudeKeySet,
        )
        SummaryRow(
            label = stringResource(R.string.setup_done_lock),
            value = state.lockMode.label(),
            ok = state.lockMode != AppLockMode.OFF,
        )
        Spacer(Modifier.height(8.dp))
        Button(onClick = onOpenApp, modifier = Modifier.fillMaxWidth()) {
            Text(stringResource(if (state.rerun) R.string.setup_done_button else R.string.setup_open_app))
        }
    }
}

@Composable
private fun SummaryRow(label: String, value: String, ok: Boolean) {
    Row(
        Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(label, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
        StatusPill(value, tone = if (ok) Tone.SUCCESS else Tone.NEUTRAL)
    }
}

/** A step's title and what it is for. */
@Composable
private fun StepHeading(title: String, body: String) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(title, style = MaterialTheme.typography.headlineSmall)
        MutedText(body, style = MaterialTheme.typography.bodyMedium)
    }
}
