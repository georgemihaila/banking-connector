package com.example.moneymatterconnector.ui.lock

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.moneymatterconnector.R
import com.example.moneymatterconnector.security.AppLockMode
import com.example.moneymatterconnector.security.PinResult
import com.example.moneymatterconnector.ui.components.rememberResumeKey
import com.example.moneymatterconnector.ui.theme.MoneymatterConnectorTheme

/**
 * Puts the lock screen over the app while the app lock is on. The app's content stays composed underneath, so the
 * navigation and its place survive a re-lock. While locked the content is hidden from accessibility, the lock screen
 * takes every touch, and Back leaves the app instead of navigating underneath.
 */
@Composable
fun AppLockGate(
    vm: AppLockViewModel = hiltViewModel(),
    content: @Composable () -> Unit,
) {
    val state by vm.state.collectAsStateWithLifecycle()
    val locked = state.locked
    Box(Modifier.fillMaxSize()) {
        Box(Modifier.fillMaxSize().then(if (locked) Modifier.clearAndSetSemantics { } else Modifier)) {
            content()
        }
        if (locked) {
            val activity = LocalContext.current.findFragmentActivity()
            BackHandler { activity.moveTaskToBack(true) }
            LockScreen(
                mode = state.mode,
                lockedUntilMs = state.lockedUntil,
                onSubmitPin = vm::submitPin,
                onFingerprintUnlock = vm::unlockWithBiometrics,
            )
        }
    }
}

/** Takes every touch on this area, so nothing underneath it receives one. */
private fun Modifier.consumeAllPointers(): Modifier = pointerInput(Unit) {
    awaitPointerEventScope {
        while (true) awaitPointerEvent().changes.forEach { it.consume() }
    }
}

/**
 * The lock screen. In the fingerprint mode it opens the fingerprint prompt once when it appears, and the button under
 * the keypad opens it again. Without a fingerprint enrolled, the mode falls back to the PIN and says so.
 */
@Composable
fun LockScreen(
    mode: AppLockMode,
    lockedUntilMs: Long,
    onSubmitPin: suspend (String) -> PinResult,
    onFingerprintUnlock: () -> Unit,
) {
    val context = LocalContext.current
    val resume = rememberResumeKey()
    val biometricAvailable = remember(resume) { biometricsAvailable(context) }
    val useFingerprint = mode == AppLockMode.BIOMETRIC_OR_PIN && biometricAvailable
    val activity = remember(context) { context.findFragmentActivity() }

    val promptTitle = stringResource(R.string.app_lock_prompt_unlock)
    val usePin = stringResource(R.string.app_lock_prompt_use_pin)
    var fingerprintError by remember { mutableStateOf<String?>(null) }
    fun askFingerprint() {
        activity.showBiometricPrompt(
            title = promptTitle,
            negativeText = usePin,
            onSuccess = onFingerprintUnlock,
            onFallback = {},
            onError = { fingerprintError = it },
        )
    }

    // Saved across a rotation, so the prompt does not open again on its own after the user has dismissed it.
    var asked by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(useFingerprint) {
        if (useFingerprint && !asked) {
            asked = true
            askFingerprint()
        }
    }

    Surface(Modifier.fillMaxSize().consumeAllPointers(), color = MaterialTheme.colorScheme.background) {
        Column(
            Modifier.fillMaxSize().safeDrawingPadding().padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Image(
                painter = painterResource(R.mipmap.ic_launcher),
                contentDescription = null,
                modifier = Modifier.size(72.dp),
            )
            Spacer(Modifier.height(12.dp))
            Text(stringResource(R.string.app_name), style = MaterialTheme.typography.headlineSmall)
            Spacer(Modifier.height(24.dp))
            PinEntry(
                title = stringResource(if (useFingerprint) R.string.app_lock_title_fingerprint else R.string.app_lock_title_pin),
                lockedUntilMs = lockedUntilMs,
                onSubmit = onSubmitPin,
                supporting = when {
                    mode == AppLockMode.BIOMETRIC_OR_PIN && !biometricAvailable -> stringResource(R.string.app_lock_no_fingerprint)
                    else -> fingerprintError
                },
                confirmLabel = stringResource(R.string.app_lock_unlock),
                onUseFingerprint = if (useFingerprint) ({ askFingerprint() }) else null,
            )
        }
    }
}

@Preview(name = "Light", showBackground = true)
@Preview(name = "Dark", showBackground = true, uiMode = android.content.res.Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun LockScreenPinPreview() {
    MoneymatterConnectorTheme(dynamicColor = false) {
        Surface(Modifier.fillMaxSize()) {
            Column(
                Modifier.fillMaxSize().padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                PinEntry(
                    title = stringResource(R.string.app_lock_title_pin),
                    lockedUntilMs = 0L,
                    onSubmit = { PinResult.Wrong(attemptsLeft = 3) },
                    supporting = null,
                )
            }
        }
    }
}
