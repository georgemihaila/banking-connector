package com.example.bankingconnector.ui.setup

import android.content.Intent
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.bankingconnector.data.MonitoredApp
import com.example.bankingconnector.data.repository.DevicePermissions
import com.example.bankingconnector.data.repository.InstalledApp
import com.example.bankingconnector.data.repository.MonitoredAppSource
import com.example.bankingconnector.data.repository.PresetImportResult
import com.example.bankingconnector.data.repository.PresetImporter
import com.example.bankingconnector.data.repository.SetupRepository
import com.example.bankingconnector.destination.DestinationRegistry
import com.example.bankingconnector.destination.DestinationSettings
import com.example.bankingconnector.destination.DestinationText
import com.example.bankingconnector.destination.DestinationType
import com.example.bankingconnector.domain.presets.BankPreset
import com.example.bankingconnector.security.AppLock
import com.example.bankingconnector.net.ClaudeKeyCheck
import com.example.bankingconnector.net.ClaudeKeyProblem
import com.example.bankingconnector.security.AppLockMode
import com.example.bankingconnector.ui.PermissionState
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

/** One destination as the wizard lists it. */
data class SetupDestination(
    val type: DestinationType,
    val name: String,
    /** Every required field is saved, so the destination can be used. */
    val configured: Boolean,
    /** The destination transactions go to now. */
    val active: Boolean,
)

/** Everything the wizard screen shows. Derived values (what Next needs) are computed from these fields. */
data class SetupUiState(
    val step: SetupStep = SetupStep.WELCOME,
    /** True when the wizard was opened again from Settings, so it returns there instead of the Home tab. */
    val rerun: Boolean = false,
    val destinations: List<SetupDestination> = emptyList(),
    /** The destination the user last opened from the list. It becomes active once it is set up. */
    val selected: DestinationType? = null,
    val permissions: PermissionState = PermissionState(listener = false, notifications = false, battery = false, location = false),
    val claudeKeySet: Boolean = false,
    val lockMode: AppLockMode = AppLockMode.OFF,
    val monitored: List<MonitoredApp> = emptyList(),
    /** The phone's apps, once the list has been read. Null before that. */
    val installed: List<InstalledApp>? = null,
    val installedLoading: Boolean = false,
    /** True while the Claude key is being checked with the API. */
    val claudeChecking: Boolean = false,
    /** Why the last Claude key was not accepted. Null when none was refused. */
    val claudeProblem: ClaudeKeyProblem? = null,
) {
    val facts: SetupFacts
        get() = SetupFacts(
            destinationConfigured = destinations.any { it.configured },
            listenerGranted = permissions.listener,
        )

    /** Next is allowed: the step's requirement is met. */
    val canContinue: Boolean get() = SetupFlow.canContinue(step, facts)

    /** Skip is offered on this step. */
    val canSkip: Boolean get() = SetupFlow.canSkip(step)

    /** The active destination, when it is set up. Null otherwise. */
    val activeDestination: SetupDestination? get() = destinations.firstOrNull { it.active && it.configured }
}

/**
 * State and actions of the setup wizard. The step survives a rotation or a process death, because it is kept in the
 * [SavedStateHandle]. The rules for each step are in [SetupFlow]. Permissions, destinations and the Claude key are read
 * again by [refresh], which the screen calls each time it comes back to the front.
 */
@HiltViewModel
class SetupViewModel @Inject constructor(
    private val savedStateHandle: SavedStateHandle,
    private val setup: SetupRepository,
    private val registry: DestinationRegistry,
    private val settings: DestinationSettings,
    private val text: DestinationText,
    private val device: DevicePermissions,
    private val apps: MonitoredAppSource,
    private val presets: PresetImporter,
    private val appLock: AppLock,
    private val claudeKeys: ClaudeKeyCheck,
) : ViewModel() {

    private val _state = MutableStateFlow(
        SetupUiState(
            step = savedStateHandle.get<String>(KEY_STEP)?.let(::stepNamed) ?: SetupStep.WELCOME,
            rerun = savedStateHandle.get<Boolean>(ARG_RERUN) ?: false,
            selected = savedStateHandle.get<String>(KEY_SELECTED)?.let(::destinationNamed),
        ),
    )
    val uiState: StateFlow<SetupUiState> = _state.asStateFlow()

    /** One item per finished preset import, for the screen to show as a snackbar. */
    private val importOutcomes = Channel<PresetImportResult>(Channel.BUFFERED)
    val presetImports: Flow<PresetImportResult> = importOutcomes.receiveAsFlow()

    init {
        refresh()
        viewModelScope.launch { apps.monitored.collect { list -> _state.update { it.copy(monitored = list) } } }
        viewModelScope.launch {
            appLock.state.collect { lock -> _state.update { it.copy(lockMode = lock.mode) } }
        }
        // The destination page sets this flag when its Save returns here: the wizard then moves on.
        viewModelScope.launch {
            savedStateHandle.getStateFlow(KEY_DESTINATION_SAVED, false).collect { saved ->
                if (saved) {
                    savedStateHandle[KEY_DESTINATION_SAVED] = false
                    refresh()
                    if (_state.value.step == SetupStep.DESTINATION) next()
                }
            }
        }
    }

    /**
     * Reads the destinations, permissions and Claude key again. If the destination the user picked is now set up, it
     * becomes the active one, so a destination configured from the wizard is the one transactions go to.
     */
    fun refresh() {
        val chosen = _state.value.selected
        if (chosen != null && registry.isConfigured(chosen) && settings.activeDestination != chosen) {
            settings.activeDestination = chosen
        }
        val active = settings.activeDestination
        _state.update {
            it.copy(
                destinations = DestinationType.entries
                    .filter { type -> registry.provider(type) != null }
                    .map { type ->
                        SetupDestination(
                            type = type,
                            name = text.nameOf(type),
                            configured = registry.isConfigured(type),
                            active = type == active,
                        )
                    },
                permissions = PermissionState(
                    listener = device.listenerEnabled(),
                    notifications = device.notificationsEnabled(),
                    battery = device.batteryUnrestricted(),
                    location = device.locationAllowed(),
                ),
                claudeKeySet = setup.claudeKeySet,
            )
        }
    }

    /** Next: moves on if the step's requirement is met. */
    fun next() {
        val state = _state.value
        if (state.canContinue) moveTo(SetupFlow.next(state.step))
    }

    /** Skip: moves on without the step's requirement, where the step allows it. */
    fun skip() {
        val state = _state.value
        if (state.canSkip) moveTo(SetupFlow.next(state.step))
    }

    /**
     * Back: goes to the previous step. Returns false on the welcome screen, where the caller should leave the wizard.
     */
    fun back(): Boolean {
        val previous = SetupFlow.previous(_state.value.step) ?: return false
        moveTo(previous)
        return true
    }

    /** Remembers the destination the user opened, so it can be made active once it is set up. */
    fun pickDestination(type: DestinationType) {
        savedStateHandle[KEY_SELECTED] = type.name
        _state.update { it.copy(selected = type) }
    }

    /** Opens the system page where notification access is granted. */
    fun listenerSettingsIntent(): Intent = device.listenerSettingsIntent()

    /** Opens the system prompt that lets the app run without battery restrictions. */
    fun batteryIntent(): Intent = device.batteryIntent()

    /** Reads the phone's installed apps, once. Called when the apps step opens. */
    fun loadInstalled() {
        val state = _state.value
        if (state.installed != null || state.installedLoading) return
        _state.update { it.copy(installedLoading = true) }
        viewModelScope.launch {
            try {
                val list = apps.installedApps()
                _state.update { it.copy(installed = list) }
            } finally {
                _state.update { it.copy(installedLoading = false) }
            }
        }
    }

    /** Turns monitoring of one app on or off. */
    fun setAppEnabled(app: InstalledApp, enabled: Boolean) {
        viewModelScope.launch { apps.setEnabled(app, enabled) }
    }

    /** Adds the bank's default rules. The result goes out through [presetImports]. */
    fun importPreset(preset: BankPreset) {
        viewModelScope.launch { importOutcomes.send(presets.importPreset(preset)) }
    }

    /** Saves the Claude key. Blank clears it. */
    fun saveClaudeKey(key: String) {
        setup.saveClaudeKey(key)
        _state.update { it.copy(claudeKeySet = setup.claudeKeySet) }
    }

    /**
     * Checks the Claude key with the API. A key that works is saved and the wizard moves on. A key that is refused, or
     * that could not be checked, stays in the field with the reason, so it can be corrected.
     */
    fun submitClaudeKey(key: String) {
        if (_state.value.claudeChecking) return
        val trimmed = key.trim()
        _state.update { it.copy(claudeChecking = true, claudeProblem = null) }
        viewModelScope.launch {
            val problem = claudeKeys.check(trimmed)
            _state.update { it.copy(claudeChecking = false, claudeProblem = problem) }
            if (problem == null) {
                saveClaudeKey(trimmed)
                // Only move on if the user is still on this step, not after going back while the check ran.
                if (_state.value.step == SetupStep.CLAUDE) next()
            }
        }
    }

    /**
     * Applies the app lock the user chose on the protect step, then moves on. The screen only offers this while the
     * lock is off, so an existing PIN is never replaced without the check on the lock settings.
     */
    fun applyLock(mode: AppLockMode, pin: String?) {
        viewModelScope.launch { appLock.applySetup(mode, pin) }
        next()
    }

    /** Marks the setup finished. The screen then opens the app. */
    fun finish() {
        setup.markCompleted()
    }

    private fun moveTo(step: SetupStep) {
        savedStateHandle[KEY_STEP] = step.name
        _state.update { it.copy(step = step) }
    }

    private fun stepNamed(name: String): SetupStep? = SetupStep.entries.firstOrNull { it.name == name }

    private fun destinationNamed(name: String): DestinationType? = DestinationType.entries.firstOrNull { it.name == name }

    companion object {
        /** The route argument that says the wizard was opened from Settings. */
        const val ARG_RERUN = "rerun"

        /** The saved-state key that holds the current step's name. */
        const val KEY_STEP = "step"

        /** The saved-state key the destination page sets when its Save returns to the wizard. */
        const val KEY_DESTINATION_SAVED = "destinationSaved"
        private const val KEY_SELECTED = "selected"
    }
}
