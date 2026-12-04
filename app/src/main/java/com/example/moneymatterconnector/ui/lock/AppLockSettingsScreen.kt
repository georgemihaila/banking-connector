package com.example.moneymatterconnector.ui.lock

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.RadioButton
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
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.moneymatterconnector.R
import com.example.moneymatterconnector.security.AppLockMode
import com.example.moneymatterconnector.security.AppLockState
import com.example.moneymatterconnector.security.LockGrace
import com.example.moneymatterconnector.security.PinResult
import com.example.moneymatterconnector.ui.components.CardListItem
import com.example.moneymatterconnector.ui.components.MutedText
import com.example.moneymatterconnector.ui.components.SubPageScaffold
import com.example.moneymatterconnector.ui.components.listContentPadding
import com.example.moneymatterconnector.ui.components.rememberResumeKey
import com.example.moneymatterconnector.ui.theme.MoneymatterConnectorTheme

/** What a change in the settings is for: a new mode, or a new PIN. */
private enum class SetupIntent { MODE, CHANGE_PIN }

/**
 * The app lock settings: the mode, the PIN and how long the app may be away before it locks. Once the lock is on,
 * changing it asks for the fingerprint or the current PIN first.
 */
@Composable
fun AppLockSettingsScreen(vm: AppLockViewModel = hiltViewModel(), onBack: () -> Unit) {
    val state by vm.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val resume = rememberResumeKey()
    val biometricAvailable = remember(resume) { biometricsAvailable(context) }
    AppLockSettingsContent(
        state = state,
        biometricAvailable = biometricAvailable,
        onBack = onBack,
        onSubmitPin = vm::submitPin,
        onApplySetup = vm::applySetup,
        onSetGrace = vm::setGrace,
    )
}

/**
 * The stateless app lock settings page. Opens a sheet to choose the mode and PIN, a dialog for the grace period, and,
 * when the lock is on, a fingerprint or PIN check before either change.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppLockSettingsContent(
    state: AppLockState,
    biometricAvailable: Boolean,
    onBack: () -> Unit,
    onSubmitPin: suspend (String) -> PinResult,
    onApplySetup: (AppLockMode, String?) -> Unit,
    onSetGrace: (LockGrace) -> Unit,
) {
    var confirming by remember { mutableStateOf<SetupIntent?>(null) }
    var setup by remember { mutableStateOf<SetupIntent?>(null) }
    var graceOpen by remember { mutableStateOf(false) }

    fun change(intent: SetupIntent) {
        if (state.mode == AppLockMode.OFF) setup = intent else confirming = intent
    }

    SubPageScaffold(title = stringResource(R.string.app_lock_title), onBack = onBack) { padding ->
        LazyColumn(
            contentPadding = listContentPadding(padding, extraBottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            item {
                CardListItem(
                    headline = { Text(stringResource(R.string.app_lock_title)) },
                    leading = { Icon(Icons.Filled.Lock, contentDescription = null) },
                    supporting = { Text(state.mode.label(), maxLines = 2) },
                    onClick = { change(SetupIntent.MODE) },
                )
            }
            if (state.hasPin) {
                item {
                    CardListItem(
                        headline = { Text(stringResource(R.string.app_lock_change_pin)) },
                        leading = { Icon(Icons.Filled.Key, contentDescription = null) },
                        onClick = { change(SetupIntent.CHANGE_PIN) },
                    )
                }
            }
            item {
                CardListItem(
                    headline = { Text(stringResource(R.string.app_lock_grace_row)) },
                    leading = { Icon(Icons.Filled.Timer, contentDescription = null) },
                    supporting = { Text(state.grace.label(), maxLines = 2) },
                    onClick = { graceOpen = true },
                )
            }
            item {
                MutedText(
                    stringResource(R.string.app_lock_hint),
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                )
            }
        }
    }

    confirming?.let { intent ->
        ConfirmChangeSheet(
            mode = state.mode,
            biometricAvailable = biometricAvailable,
            lockedUntilMs = state.lockedUntil,
            onSubmitPin = onSubmitPin,
            onAuthorized = {
                confirming = null
                setup = intent
            },
            onDismiss = { confirming = null },
        )
    }

    setup?.let { intent ->
        ModalBottomSheet(onDismissRequest = { setup = null }) {
            AppLockSetupContent(
                initialMode = state.mode,
                hasPin = state.hasPin,
                biometricAvailable = biometricAvailable,
                initialChangePin = intent == SetupIntent.CHANGE_PIN,
                onConfirm = { mode, pin ->
                    onApplySetup(mode, pin)
                    setup = null
                },
            )
        }
    }

    if (graceOpen) {
        GraceDialog(
            current = state.grace,
            onSelect = {
                onSetGrace(it)
                graceOpen = false
            },
            onDismiss = { graceOpen = false },
        )
    }
}

/**
 * Asks the user to confirm before a change. In the fingerprint mode the fingerprint prompt opens first, and the PIN
 * sheet is the fallback. In the PIN mode only the PIN sheet is shown.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ConfirmChangeSheet(
    mode: AppLockMode,
    biometricAvailable: Boolean,
    lockedUntilMs: Long,
    onSubmitPin: suspend (String) -> PinResult,
    onAuthorized: () -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val activity = remember(context) { context.findFragmentActivity() }
    val useFingerprint = mode == AppLockMode.BIOMETRIC_OR_PIN && biometricAvailable
    var showPin by rememberSaveable { mutableStateOf(!useFingerprint) }
    var asked by rememberSaveable { mutableStateOf(false) }
    var fingerprintError by remember { mutableStateOf<String?>(null) }

    val promptTitle = stringResource(R.string.app_lock_prompt_confirm)
    val usePin = stringResource(R.string.app_lock_prompt_use_pin)
    fun askFingerprint() {
        activity.showBiometricPrompt(
            title = promptTitle,
            negativeText = usePin,
            onSuccess = onAuthorized,
            onFallback = { showPin = true },
            onError = { fingerprintError = it },
        )
    }

    LaunchedEffect(useFingerprint) {
        if (useFingerprint && !asked) {
            asked = true
            askFingerprint()
        }
    }

    if (showPin) {
        ModalBottomSheet(onDismissRequest = onDismiss) {
            PinEntry(
                title = stringResource(R.string.app_lock_prompt_confirm),
                lockedUntilMs = lockedUntilMs,
                onSubmit = { pin ->
                    val result = onSubmitPin(pin)
                    if (result == PinResult.Accepted) onAuthorized()
                    result
                },
                modifier = Modifier.padding(bottom = 24.dp),
                supporting = fingerprintError ?: stringResource(R.string.app_lock_auth_hint),
                confirmLabel = stringResource(R.string.app_lock_confirm),
                onUseFingerprint = if (useFingerprint) ({ askFingerprint() }) else null,
            )
        }
    }
}

@Composable
private fun GraceDialog(
    current: LockGrace,
    onSelect: (LockGrace) -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.app_lock_grace_title)) },
        text = {
            Column(Modifier.selectableGroup()) {
                LockGrace.entries.forEach { grace ->
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .heightIn(min = 56.dp)
                            .selectable(selected = current == grace, onClick = { onSelect(grace) }, role = Role.RadioButton),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(selected = current == grace, onClick = null)
                        Text(grace.label(), style = MaterialTheme.typography.bodyLarge, modifier = Modifier.padding(start = 8.dp))
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) } },
    )
}

@Preview(name = "Light", showBackground = true)
@Preview(name = "Dark", showBackground = true, uiMode = android.content.res.Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun AppLockSettingsPreview() {
    MoneymatterConnectorTheme(dynamicColor = false) {
        AppLockSettingsContent(
            state = AppLockState(
                mode = AppLockMode.BIOMETRIC_OR_PIN,
                grace = LockGrace.THIRTY_SECONDS,
                hasPin = true,
                locked = false,
                lockedUntil = 0L,
            ),
            biometricAvailable = true,
            onBack = {},
            onSubmitPin = { PinResult.Accepted },
            onApplySetup = { _, _ -> },
            onSetGrace = {},
        )
    }
}
