package com.example.bankingconnector.ui.lock

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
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
import androidx.compose.ui.unit.dp
import com.example.bankingconnector.R
import com.example.bankingconnector.security.AppLockMode
import com.example.bankingconnector.security.LockGrace
import com.example.bankingconnector.security.PinHasher
import com.example.bankingconnector.ui.components.MutedText

/**
 * Mode choice and PIN entry for setting up the app lock. Reusable, so a setup wizard can show it as a step.
 *
 * [onConfirm] gets the chosen mode and the new PIN. The PIN is null when the mode is off, or when a PIN is already set
 * and the user keeps it. [hasPin] says whether a PIN is already set; if so, [initialChangePin] opens the PIN section
 * straight away.
 */
@Composable
fun AppLockSetupContent(
    initialMode: AppLockMode,
    hasPin: Boolean,
    biometricAvailable: Boolean,
    onConfirm: (AppLockMode, String?) -> Unit,
    modifier: Modifier = Modifier,
    initialChangePin: Boolean = false,
    /**
     * The wizard's form: confirming the new PIN is the save. In the fingerprint mode the fingerprint is checked first,
     * and [onConfirm] runs only when it matches. Without it the form keeps its own Save button.
     */
    confirmOnPin: Boolean = false,
) {
    var mode by rememberSaveable { mutableStateOf(initialMode) }
    var changePin by rememberSaveable { mutableStateOf(initialChangePin) }
    var newPin by remember { mutableStateOf<String?>(null) }
    val pinNeeded = mode != AppLockMode.OFF && (!hasPin || changePin)
    val canSave = mode == AppLockMode.OFF || !pinNeeded || newPin != null
    val context = LocalContext.current
    var fingerprintProblem by remember { mutableStateOf<String?>(null) }
    val promptTitle = stringResource(R.string.app_lock_prompt_confirm)
    val cancelText = stringResource(R.string.action_cancel)
    val notConfirmed = stringResource(R.string.app_lock_fingerprint_not_confirmed)
    val onPinConfirmed: (String) -> Unit = { pin ->
        if (mode == AppLockMode.BIOMETRIC_OR_PIN && biometricAvailable) {
            fingerprintProblem = null
            context.findFragmentActivity().showBiometricPrompt(
                title = promptTitle,
                negativeText = cancelText,
                onSuccess = { onConfirm(mode, pin) },
                onFallback = { fingerprintProblem = notConfirmed },
                onError = { fingerprintProblem = it },
            )
        } else {
            onConfirm(mode, pin)
        }
    }

    Column(
        modifier.verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        AppLockModeOptions(selected = mode, biometricAvailable = biometricAvailable, onSelect = { mode = it })
        if (mode != AppLockMode.OFF && hasPin) {
            TextButton(onClick = {
                changePin = !changePin
                newPin = null
            }) {
                Text(stringResource(if (changePin) R.string.app_lock_keep_pin else R.string.app_lock_change_pin))
            }
        }
        if (pinNeeded) {
            NewPinEntry(
                onPinReady = { newPin = it },
                onPinConfirmed = if (confirmOnPin) onPinConfirmed else null,
                modifier = Modifier.fillMaxWidth(),
            )
        }
        fingerprintProblem?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error) }
        if (!(confirmOnPin && pinNeeded)) {
            Button(
                onClick = { onConfirm(mode, if (pinNeeded) newPin else null) },
                enabled = canSave,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(stringResource(R.string.action_save))
            }
        }
    }
}

/**
 * Asks for a new PIN twice, and reports it through [onPinReady] once both entries match. It reports null while the PIN
 * is not ready, and again when this leaves the screen, so a PIN is never kept after its entry is hidden.
 */
@Composable
fun NewPinEntry(
    onPinReady: (String?) -> Unit,
    modifier: Modifier = Modifier,
    /** Called once with the confirmed PIN, when the two entries match. */
    onPinConfirmed: ((String) -> Unit)? = null,
) {
    var first by remember { mutableStateOf<String?>(null) }
    var entry by remember { mutableStateOf("") }
    var mismatch by remember { mutableStateOf(false) }
    DisposableEffect(Unit) {
        onDispose { onPinReady(null) }
    }

    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(
            stringResource(if (first == null) R.string.app_lock_pin_choose else R.string.app_lock_pin_repeat),
            style = MaterialTheme.typography.titleMedium,
        )
        if (mismatch) {
            Text(stringResource(R.string.app_lock_pin_mismatch), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error)
        }
        PinDots(entered = entry.length)
        PinKeypad(
            enabled = true,
            onDigit = { digit -> if (entry.length < PinHasher.MAX_LENGTH) entry += digit },
            onDelete = { entry = entry.dropLast(1) },
        )
        Button(
            enabled = entry.length >= PinHasher.MIN_LENGTH,
            onClick = {
                val previous = first
                when {
                    previous == null -> {
                        first = entry
                        entry = ""
                        mismatch = false
                        onPinReady(null)
                    }
                    entry == previous -> {
                        onPinReady(previous)
                        onPinConfirmed?.invoke(previous)
                    }
                    else -> {
                        first = null
                        entry = ""
                        mismatch = true
                        onPinReady(null)
                    }
                }
            },
        ) {
            Text(stringResource(if (first == null) R.string.app_lock_next else R.string.app_lock_confirm))
        }
    }
}

/** The three modes as radio buttons, each with a line saying what it does. */
@Composable
fun AppLockModeOptions(
    selected: AppLockMode,
    biometricAvailable: Boolean,
    onSelect: (AppLockMode) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier.selectableGroup()) {
        AppLockMode.entries.forEach { mode ->
            val description = when {
                mode == AppLockMode.BIOMETRIC_OR_PIN && !biometricAvailable -> stringResource(R.string.app_lock_no_fingerprint)
                else -> stringResource(mode.descriptionRes())
            }
            Row(
                Modifier
                    .fillMaxWidth()
                    .heightIn(min = 56.dp)
                    .selectable(selected = selected == mode, onClick = { onSelect(mode) }, role = Role.RadioButton),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                RadioButton(selected = selected == mode, onClick = null)
                Column(Modifier.padding(start = 8.dp)) {
                    Text(mode.label(), style = MaterialTheme.typography.bodyLarge)
                    MutedText(description, style = MaterialTheme.typography.bodySmall)
                }
            }
        }
    }
}

/** The name of a mode, as shown in lists. */
@Composable
fun AppLockMode.label(): String = stringResource(
    when (this) {
        AppLockMode.OFF -> R.string.app_lock_mode_off
        AppLockMode.BIOMETRIC_OR_PIN -> R.string.app_lock_mode_fingerprint
        AppLockMode.PIN -> R.string.app_lock_mode_pin
    },
)

private fun AppLockMode.descriptionRes(): Int = when (this) {
    AppLockMode.OFF -> R.string.app_lock_mode_off_desc
    AppLockMode.BIOMETRIC_OR_PIN -> R.string.app_lock_mode_fingerprint_desc
    AppLockMode.PIN -> R.string.app_lock_mode_pin_desc
}

/** The grace period, as shown in lists and in its choice dialog. */
@Composable
fun LockGrace.label(): String = stringResource(
    when (this) {
        LockGrace.IMMEDIATELY -> R.string.app_lock_grace_immediately
        LockGrace.THIRTY_SECONDS -> R.string.app_lock_grace_30s
        LockGrace.ONE_MINUTE -> R.string.app_lock_grace_1m
        LockGrace.FIVE_MINUTES -> R.string.app_lock_grace_5m
    },
)
