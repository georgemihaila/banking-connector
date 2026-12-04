package com.example.moneymatterconnector.ui.apps

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.moneymatterconnector.data.MonitoredApp
import com.example.moneymatterconnector.data.repository.AppRepository
import com.example.moneymatterconnector.data.repository.InstalledApp
import com.example.moneymatterconnector.data.repository.SettingsRepository
import com.example.moneymatterconnector.net.Account
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

/** What the Apps screen shows. [installed] is null while the installed-app list is still loading. */
data class AppsUiState(
    val monitored: List<MonitoredApp> = emptyList(),
    val installed: List<InstalledApp>? = null,
    val accounts: List<Account> = emptyList(),
    val defaultAccountId: String? = null,
    /** False for a destination that takes no account, such as a CSV file. The account choice is then hidden. */
    val requiresAccount: Boolean = true,
)

@HiltViewModel
class AppsViewModel @Inject constructor(
    private val apps: AppRepository,
    private val settings: SettingsRepository,
) : ViewModel() {

    private val installed = MutableStateFlow<List<InstalledApp>?>(null)

    val uiState: StateFlow<AppsUiState> = combine(apps.monitored, settings.state, installed) { monitored, s, installedApps ->
        AppsUiState(
            monitored = monitored,
            installed = installedApps,
            accounts = s.accounts,
            defaultAccountId = s.defaultAccountId,
            requiresAccount = s.activeRequiresAccount,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), AppsUiState())

    init {
        viewModelScope.launch { installed.value = apps.installedApps() }
    }

    fun setEnabled(app: InstalledApp, enabled: Boolean) = viewModelScope.launch { apps.setEnabled(app, enabled) }

    fun setAccount(app: InstalledApp, accountId: String?) = viewModelScope.launch { apps.setAccount(app, accountId) }
}
