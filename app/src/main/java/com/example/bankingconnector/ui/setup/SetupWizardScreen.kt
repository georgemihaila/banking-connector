package com.example.bankingconnector.ui.setup

import android.Manifest
import android.content.res.Configuration
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.bankingconnector.R
import com.example.bankingconnector.data.repository.InstalledApp
import com.example.bankingconnector.destination.DestinationType
import com.example.bankingconnector.domain.presets.BankPreset
import com.example.bankingconnector.security.AppLockMode
import com.example.bankingconnector.ui.PermissionState
import com.example.bankingconnector.ui.appDetailsIntent
import com.example.bankingconnector.ui.components.LocalSnackbarHostState
import com.example.bankingconnector.ui.components.MutedText
import com.example.bankingconnector.ui.components.rememberResumeKey
import com.example.bankingconnector.ui.lock.biometricsAvailable
import com.example.bankingconnector.ui.theme.BankingConnectorTheme

/**
 * The first-run setup wizard: welcome, destination, permissions, apps, Claude key, app lock and a summary. It replaces
 * the tabs until it is finished, and Settings opens it again. This is the stateful entry point: it reads the
 * [SetupViewModel], asks for the permissions and forwards the navigation.
 */
@Composable
fun SetupWizardScreen(
    vm: SetupViewModel = hiltViewModel(),
    onPickDestination: (DestinationType) -> Unit,
    onRestore: () -> Unit,
    onFinished: () -> Unit,
) {
    val state by vm.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val resume = rememberResumeKey()
    val biometricAvailable = remember(resume) { biometricsAvailable(context) }
    val snackbar = LocalSnackbarHostState.current
    val resources = context.resources

    // Permissions are read again each time the wizard comes back to the front, including from a system settings page.
    LaunchedEffect(resume) { vm.refresh() }
    LaunchedEffect(state.step) { if (state.step == SetupStep.APPS) vm.loadInstalled() }
    LaunchedEffect(vm) {
        vm.presetImports.collect { result ->
            snackbar.showSnackbar(
                resources.getQuantityString(R.plurals.presets_import_result, result.added, result.added, result.skipped),
            )
        }
    }

    // Each permission request reports back by re-reading the state.
    val notificationsPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { vm.refresh() }
    val locationPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { vm.refresh() }

    // Back on a later step goes to the step before. On the welcome screen the system back leaves the wizard.
    BackHandler(enabled = state.step != SetupStep.WELCOME) { vm.back() }

    SetupWizardContent(
        state = state,
        biometricAvailable = biometricAvailable,
        painter = painterResource(R.drawable.ic_launcher_foreground),
        onStart = vm::next,
        onRestore = onRestore,
        onBack = { vm.back() },
        onNext = vm::next,
        onSkip = vm::skip,
        onPickDestination = { type ->
            vm.pickDestination(type)
            onPickDestination(type)
        },
        onOpenListenerSettings = { context.startActivity(vm.listenerSettingsIntent()) },
        onRequestNotifications = { notificationsPermission.launch(Manifest.permission.POST_NOTIFICATIONS) },
        onOpenBatterySettings = { context.startActivity(vm.batteryIntent()) },
        onRequestLocation = { locationPermission.launch(Manifest.permission.ACCESS_FINE_LOCATION) },
        onOpenAppSettings = { context.startActivity(appDetailsIntent(context)) },
        onSetAppEnabled = vm::setAppEnabled,
        onImportPreset = vm::importPreset,
        onSaveClaudeKey = vm::submitClaudeKey,
        onApplyLock = vm::applyLock,
        onOpenApp = {
            vm.finish()
            onFinished()
        },
    )
}

/**
 * The wizard without its state. The step body changes with a slide, forward or back. The progress bar and the buttons
 * sit at the top and bottom, and the step's content keeps the space between them.
 */
@Composable
fun SetupWizardContent(
    state: SetupUiState,
    biometricAvailable: Boolean,
    painter: Painter,
    onStart: () -> Unit,
    onRestore: () -> Unit,
    onBack: () -> Unit,
    onNext: () -> Unit,
    onSkip: () -> Unit,
    onPickDestination: (DestinationType) -> Unit,
    onOpenListenerSettings: () -> Unit,
    onRequestNotifications: () -> Unit,
    onOpenBatterySettings: () -> Unit,
    onRequestLocation: () -> Unit,
    onOpenAppSettings: () -> Unit,
    onSetAppEnabled: (InstalledApp, Boolean) -> Unit,
    onImportPreset: (BankPreset) -> Unit,
    onSaveClaudeKey: (String) -> Unit,
    onApplyLock: (AppLockMode, String?) -> Unit,
    onOpenApp: () -> Unit,
) {
    Scaffold(
        // The top inset is the status bar; the bottom is handled by the buttons' own padding.
        contentWindowInsets = WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal),
        bottomBar = {
            if (state.step != SetupStep.WELCOME) {
                WizardButtons(state = state, onBack = onBack, onNext = onNext, onSkip = onSkip)
            }
        },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            if (state.step != SetupStep.WELCOME) StepProgress(state.step)
            AnimatedContent(
                targetState = state.step,
                modifier = Modifier.weight(1f).fillMaxWidth(),
                transitionSpec = {
                    val forward = targetState.ordinal > initialState.ordinal
                    (
                        slideInHorizontally(initialOffsetX = { full -> if (forward) full / 4 else -full / 4 }) + fadeIn()
                        ) togetherWith (
                        slideOutHorizontally(targetOffsetX = { full -> if (forward) -full / 4 else full / 4 }) + fadeOut()
                        )
                },
                label = "setup-step",
            ) { step ->
                when (step) {
                    SetupStep.WELCOME -> WelcomeStep(painter = painter, onStart = onStart, onRestore = onRestore)
                    SetupStep.DESTINATION -> DestinationStep(destinations = state.destinations, onPick = onPickDestination)
                    SetupStep.PERMISSIONS -> PermissionsStep(
                        permissions = state.permissions,
                        onOpenListenerSettings = onOpenListenerSettings,
                        onRequestNotifications = onRequestNotifications,
                        onOpenBatterySettings = onOpenBatterySettings,
                        onRequestLocation = onRequestLocation,
                        onOpenAppSettings = onOpenAppSettings,
                    )
                    SetupStep.APPS -> AppsStep(
                        state = state,
                        onSetAppEnabled = onSetAppEnabled,
                        onImportPreset = onImportPreset,
                    )
                    SetupStep.CLAUDE -> ClaudeStep(
                        keySet = state.claudeKeySet,
                        checking = state.claudeChecking,
                        problem = state.claudeProblem,
                        onSave = onSaveClaudeKey,
                    )
                    SetupStep.PROTECT -> ProtectStep(
                        lockMode = state.lockMode,
                        biometricAvailable = biometricAvailable,
                        onApply = onApplyLock,
                    )
                    SetupStep.DONE -> DoneStep(state = state, onOpenApp = onOpenApp)
                }
            }
        }
    }
}

/** "Step n of 6" and a bar that fills as the steps go by. The welcome screen is not counted. */
@Composable
private fun StepProgress(step: SetupStep) {
    val position = SetupFlow.position(step)
    Column(
        Modifier
            .fillMaxWidth()
            .padding(start = 24.dp, end = 24.dp, top = 16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        LinearProgressIndicator(
            progress = { position.toFloat() / SetupFlow.NUMBERED_STEPS },
            modifier = Modifier.fillMaxWidth(),
        )
        MutedText(
            stringResource(R.string.setup_step_counter, position, SetupFlow.NUMBERED_STEPS),
            style = MaterialTheme.typography.labelMedium,
        )
    }
}

/**
 * Back on the left; Skip and Next on the right. Next is hidden where the step's own button moves on (the app lock's
 * Save) and on the last step, where the summary has its own button. Skip shows only when Next cannot be used yet.
 */
@Composable
private fun WizardButtons(state: SetupUiState, onBack: () -> Unit, onNext: () -> Unit, onSkip: () -> Unit) {
    val lockSetsUp = state.step == SetupStep.PROTECT && state.lockMode == AppLockMode.OFF
    val showNext = state.step != SetupStep.DONE && !lockSetsUp
    val showSkip = state.canSkip && (!state.canContinue || lockSetsUp)
    Row(
        Modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        TextButton(onClick = onBack) { Text(stringResource(R.string.action_back)) }
        Spacer(Modifier.weight(1f))
        if (showSkip) {
            TextButton(onClick = onSkip) { Text(stringResource(R.string.setup_skip)) }
            Spacer(Modifier.width(8.dp))
        }
        if (showNext) {
            Button(onClick = onNext, enabled = state.canContinue) { Text(stringResource(R.string.setup_next)) }
        }
    }
}

private val previewState = SetupUiState(
    step = SetupStep.DESTINATION,
    destinations = listOf(
        SetupDestination(DestinationType.MONEYMATTER, "MoneyMatter", configured = true, active = true),
        SetupDestination(DestinationType.YNAB, "YNAB", configured = false, active = false),
        SetupDestination(DestinationType.CSV, "CSV file", configured = false, active = false),
    ),
    permissions = PermissionState(listener = false, notifications = true, battery = false, location = false),
)

@Preview(name = "Destination Light", showBackground = true)
@Preview(name = "Destination Dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun SetupDestinationPreview() {
    BankingConnectorTheme(dynamicColor = false) {
        SetupWizardContent(
            state = previewState,
            biometricAvailable = true,
            painter = painterResource(R.drawable.ic_launcher_foreground),
            onStart = {}, onRestore = {}, onBack = {}, onNext = {}, onSkip = {},
            onPickDestination = {}, onOpenListenerSettings = {}, onRequestNotifications = {},
            onOpenBatterySettings = {}, onRequestLocation = {}, onOpenAppSettings = {},
            onSetAppEnabled = { _, _ -> }, onImportPreset = {}, onSaveClaudeKey = {},
            onApplyLock = { _, _ -> }, onOpenApp = {},
        )
    }
}

@Preview(name = "Welcome Light", showBackground = true)
@Preview(name = "Welcome Dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun SetupWelcomePreview() {
    BankingConnectorTheme(dynamicColor = false) {
        SetupWizardContent(
            state = SetupUiState(),
            biometricAvailable = true,
            painter = painterResource(R.drawable.ic_launcher_foreground),
            onStart = {}, onRestore = {}, onBack = {}, onNext = {}, onSkip = {},
            onPickDestination = {}, onOpenListenerSettings = {}, onRequestNotifications = {},
            onOpenBatterySettings = {}, onRequestLocation = {}, onOpenAppSettings = {},
            onSetAppEnabled = { _, _ -> }, onImportPreset = {}, onSaveClaudeKey = {},
            onApplyLock = { _, _ -> }, onOpenApp = {},
        )
    }
}

@Preview(name = "Permissions Light", showBackground = true)
@Preview(name = "Permissions Dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun SetupPermissionsPreview() {
    BankingConnectorTheme(dynamicColor = false) {
        SetupWizardContent(
            state = previewState.copy(step = SetupStep.PERMISSIONS),
            biometricAvailable = true,
            painter = painterResource(R.drawable.ic_launcher_foreground),
            onStart = {}, onRestore = {}, onBack = {}, onNext = {}, onSkip = {},
            onPickDestination = {}, onOpenListenerSettings = {}, onRequestNotifications = {},
            onOpenBatterySettings = {}, onRequestLocation = {}, onOpenAppSettings = {},
            onSetAppEnabled = { _, _ -> }, onImportPreset = {}, onSaveClaudeKey = {},
            onApplyLock = { _, _ -> }, onOpenApp = {},
        )
    }
}
