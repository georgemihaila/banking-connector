package com.example.bankingconnector.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.bankingconnector.data.TxState
import com.example.bankingconnector.data.ThemeMode
import com.example.bankingconnector.data.repository.SettingsRepository
import com.example.bankingconnector.data.repository.SetupRepository
import com.example.bankingconnector.data.repository.TransactionRepository
import com.example.bankingconnector.ui.navigation.OpenTarget
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import javax.inject.Inject

/** App-wide state for the navigation shell: how many transactions are waiting for review, for the Outbox badge. */
@HiltViewModel
class MainViewModel @Inject constructor(
    private val transactions: TransactionRepository,
    private val setup: SetupRepository,
    settings: SettingsRepository,
) : ViewModel() {

    /** Whether the app uses the wallpaper's colours. Read once the settings are, so the theme does not flip on start. */
    val wallpaperColors: StateFlow<Boolean> = settings.state
        .map { it.wallpaperColors }
        .stateIn(viewModelScope, SharingStarted.Eagerly, settings.state.value.wallpaperColors)

    /** The chosen theme: light, dark, dark with black (OLED), or following the system. */
    val themeMode: StateFlow<ThemeMode> = settings.state
        .map { it.themeMode }
        .stateIn(viewModelScope, SharingStarted.Eagerly, settings.state.value.themeMode)

    /**
     * Whether the first-run setup is finished. Null until it has been read, so the app picks its start screen once:
     * the wizard when this is false, the Home tab when true.
     */
    val setupCompleted: StateFlow<Boolean?> = flow { emit(setup.isCompleted()) }
        .flowOn(Dispatchers.IO)
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    /** Called when a restore finishes, just before the app restarts. */
    fun markSetupCompleted() = setup.markCompleted()

    val pendingCount: StateFlow<Int> = transactions.pending
        .map { it.size }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), 0)

    /**
     * Where a tap on the notification [notificationId] goes: its transaction in the Outbox while the transaction
     * is still there, otherwise the notification on Home.
     */
    suspend fun targetFor(notificationId: Long): OpenTarget {
        val tx = transactions.transactionForNotification(notificationId)
        return if (tx != null && tx.state != TxState.REJECTED) OpenTarget.Outbox(tx.id) else OpenTarget.Home(notificationId)
    }
}
