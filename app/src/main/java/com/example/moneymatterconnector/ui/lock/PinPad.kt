package com.example.moneymatterconnector.ui.lock

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Backspace
import androidx.compose.material.icons.filled.Fingerprint
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.moneymatterconnector.R
import com.example.moneymatterconnector.security.PinHasher
import com.example.moneymatterconnector.security.PinResult
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.max

private val KeySize = 72.dp

/** Dots for the digits entered so far. Always shows at least the shortest PIN's worth, so the row does not jump. */
@Composable
fun PinDots(entered: Int, modifier: Modifier = Modifier) {
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
        repeat(max(PinHasher.MIN_LENGTH, entered)) { index ->
            Box(
                Modifier
                    .size(14.dp)
                    .clip(CircleShape)
                    .background(
                        if (index < entered) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
                    ),
            )
        }
    }
}

/** A 3 by 4 numeric keypad. The bottom row holds 0 and a delete key. */
@Composable
fun PinKeypad(
    enabled: Boolean,
    onDigit: (Char) -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        listOf("123", "456", "789").forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                row.forEach { digit ->
                    KeypadKey(enabled, onClick = { onDigit(digit) }) {
                        Text(digit.toString(), style = MaterialTheme.typography.headlineSmall)
                    }
                }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(20.dp)) {
            Spacer(Modifier.size(KeySize))
            KeypadKey(enabled, onClick = { onDigit('0') }) {
                Text("0", style = MaterialTheme.typography.headlineSmall)
            }
            KeypadKey(enabled, onClick = onDelete, description = stringResource(R.string.app_lock_delete)) {
                Icon(Icons.AutoMirrored.Filled.Backspace, contentDescription = null)
            }
        }
    }
}

@Composable
private fun KeypadKey(
    enabled: Boolean,
    onClick: () -> Unit,
    description: String? = null,
    content: @Composable () -> Unit,
) {
    Box(
        Modifier
            .size(KeySize)
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .then(if (description != null) Modifier.semantics { contentDescription = description } else Modifier),
        contentAlignment = Alignment.Center,
    ) {
        content()
    }
}

/**
 * PIN entry: the dots, a keypad, and a confirm button. [onSubmit] checks the PIN; the caller reacts to an accepted one.
 * After a wrong PIN it shows the tries left. During a pause it counts down to [lockedUntilMs] (wall-clock ms).
 * [onUseFingerprint] adds a button to the fingerprint prompt, when the mode allows it.
 */
@Composable
fun PinEntry(
    title: String,
    lockedUntilMs: Long,
    onSubmit: suspend (String) -> PinResult,
    modifier: Modifier = Modifier,
    supporting: String? = null,
    confirmLabel: String = stringResource(R.string.app_lock_confirm),
    onUseFingerprint: (() -> Unit)? = null,
) {
    // Kept in memory only, not in saved state, so the PIN is never written to a bundle.
    var pin by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var result by remember { mutableStateOf<PinResult?>(null) }
    val scope = rememberCoroutineScope()

    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(lockedUntilMs) {
        while (true) {
            now = System.currentTimeMillis()
            if (lockedUntilMs <= now) break
            delay(1_000)
        }
    }
    val secondsLeft = ((lockedUntilMs - now + 999) / 1_000).coerceAtLeast(0L).toInt()
    val paused = secondsLeft > 0
    val lastResult = result

    val feedback: String?
    val feedbackIsError: Boolean
    when {
        paused -> {
            feedback = pluralStringResource(R.plurals.app_lock_paused, secondsLeft, secondsLeft)
            feedbackIsError = true
        }
        lastResult is PinResult.Wrong -> {
            feedback = pluralStringResource(R.plurals.app_lock_wrong_pin, lastResult.attemptsLeft, lastResult.attemptsLeft)
            feedbackIsError = true
        }
        else -> {
            feedback = supporting
            feedbackIsError = false
        }
    }

    fun submit() {
        val entered = pin
        busy = true
        scope.launch {
            result = onSubmit(entered)
            pin = ""
            busy = false
        }
    }

    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Text(title, style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center)
        PinDots(entered = pin.length)
        Box(Modifier.fillMaxWidth().height(48.dp), contentAlignment = Alignment.Center) {
            if (feedback != null) {
                Text(
                    feedback,
                    style = MaterialTheme.typography.bodyMedium,
                    textAlign = TextAlign.Center,
                    color = if (feedbackIsError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 8.dp),
                )
            }
        }
        PinKeypad(
            enabled = !paused && !busy,
            onDigit = { digit -> if (pin.length < PinHasher.MAX_LENGTH) pin += digit },
            onDelete = { pin = pin.dropLast(1) },
        )
        Button(
            onClick = ::submit,
            enabled = !paused && !busy && pin.length >= PinHasher.MIN_LENGTH,
        ) {
            Text(confirmLabel)
        }
        if (onUseFingerprint != null) {
            TextButton(onClick = onUseFingerprint) {
                Icon(Icons.Filled.Fingerprint, contentDescription = null)
                Spacer(Modifier.size(8.dp))
                Text(stringResource(R.string.app_lock_use_fingerprint))
            }
        }
    }
}
