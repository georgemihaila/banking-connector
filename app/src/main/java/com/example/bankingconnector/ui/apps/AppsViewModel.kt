package com.example.bankingconnector.ui.apps

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.bankingconnector.data.MonitoredApp
import com.example.bankingconnector.data.repository.AppRepository
import com.example.bankingconnector.data.repository.CatalogRepository
import com.example.bankingconnector.data.repository.InstalledApp
import com.example.bankingconnector.data.repository.PresetImportResult
import com.example.bankingconnector.data.repository.PresetImporter
import com.example.bankingconnector.data.repository.SettingsRepository
import com.example.bankingconnector.domain.presets.BankPreset
import com.example.bankingconnector.net.Account
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

/** What the Apps screen shows. [installed] is null while the installed-app list is still loading. */
data class AppsUiState(
    val monitored: List<MonitoredApp> = emptyList(),
    val installed: List<InstalledApp>? = null,
    /** True while the installed-app list is being read from the phone. */
    val installedLoading: Boolean = false,
    val accounts: List<Account> = emptyList(),
    val defaultAccountId: String? = null,
    /** False for a destination that takes no account, such as a CSV file. The account choice is then hidden. */
    val requiresAccount: Boolean = true,
)

@HiltViewModel
class AppsViewModel @Inject constructor(
    private val apps: AppRepository,
    private val settings: SettingsRepository,
    private val presets: PresetImporter,
    private val catalog: CatalogRepository,
) : ViewModel() {

    private val importOutcomes = Channel<PresetImportResult>(Channel.BUFFERED)

    /** One item per finished import, for the screen to show as a snackbar. */
    val presetImports: Flow<PresetImportResult> = importOutcomes.receiveAsFlow()

    /** Starts as the list already read in this process, if any. Nothing reads the phone's package list until [loadInstalled]. */
    private val installed = MutableStateFlow(apps.cachedInstalledApps())
    private val installedLoading = MutableStateFlow(false)

    val uiState: StateFlow<AppsUiState> = combine(apps.monitored, settings.state, installed, installedLoading) {
        monitored, s, installedApps, loading ->
        AppsUiState(
            monitored = monitored,
            installed = installedApps,
            installedLoading = loading,
            accounts = s.accounts,
            defaultAccountId = s.defaultAccountId,
            requiresAccount = s.activeRequiresAccount,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), AppsUiState())

    /**
     * Reads the phone's installed apps, unless they are already loaded or loading. Called only when the user opens
     * the list or starts a search. The repository keeps the result, so coming back to this page does not reread it.
     */
    fun loadInstalled() {
        if (installed.value != null || installedLoading.value) return
        installedLoading.value = true
        viewModelScope.launch {
            try {
                installed.value = apps.installedApps()
            } finally {
                installedLoading.value = false
            }
        }
    }

    /**
     * Re-reads the active destination's accounts, so an account archived since the last check is no longer offered.
     * Does nothing when the destination is not set up; a failed read keeps the list that is there.
     */
    fun refreshAccounts() {
        val s = settings.state.value
        if (!s.activeConfigured) return
        viewModelScope.launch { catalog.connect(s.activeDestination) }
    }

    fun setEnabled(app: InstalledApp, enabled: Boolean) = viewModelScope.launch { apps.setEnabled(app, enabled) }

    fun setAccount(app: InstalledApp, accountId: String?) = viewModelScope.launch { apps.setAccount(app, accountId) }

    /** Adds the preset's default rules for the active destination, then reports the counts through [presetImports]. */
    fun importPreset(preset: BankPreset) = viewModelScope.launch {
        importOutcomes.send(presets.importPreset(preset))
    }
}
