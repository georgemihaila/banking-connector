package com.example.moneymatterconnector.ui.settings

import android.content.Intent
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.moneymatterconnector.data.ReviewMode
import com.example.moneymatterconnector.data.repository.DeviceStatus
import com.example.moneymatterconnector.data.repository.SettingsRepository
import com.example.moneymatterconnector.data.repository.SettingsSnapshot
import com.example.moneymatterconnector.net.Account
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import javax.inject.Inject

/** The settings list: the saved values, and whether the system permissions it links to are on. */
data class SettingsUiState(
    val serverUrl: String,
    val accounts: List<Account>,
    val defaultAccountId: String?,
    val hasClaude: Boolean,
    val claudeModel: String,
    val reviewMode: ReviewMode,
    val currency: String,
    val dedupMinutes: Int,
    val listening: Boolean,
    val batteryOk: Boolean,
)

private class DeviceState(val listening: Boolean, val batteryOk: Boolean)

private fun uiStateOf(s: SettingsSnapshot, d: DeviceState) = SettingsUiState(
    serverUrl = s.serverUrl,
    accounts = s.accounts,
    defaultAccountId = s.defaultAccountId,
    hasClaude = s.hasClaude,
    claudeModel = s.claudeModel,
    reviewMode = s.reviewMode,
    currency = s.defaultCurrency,
    dedupMinutes = s.dedupMinutes,
    listening = d.listening,
    batteryOk = d.batteryOk,
)

@HiltViewModel
class SettingsViewModel @Inject constructor(
    private val settings: SettingsRepository,
    private val status: DeviceStatus,
) : ViewModel() {

    private fun readDevice() = DeviceState(status.listenerEnabled(), status.batteryUnrestricted())

    private val device = MutableStateFlow(readDevice())

    val uiState: StateFlow<SettingsUiState> = combine(settings.state, device) { s, d -> uiStateOf(s, d) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), uiStateOf(settings.state.value, device.value))

    /** Re-reads the permission checks; called when the screen comes back from system settings. */
    fun onResume() {
        device.value = readDevice()
    }

    fun listenerSettingsIntent(): Intent = status.listenerSettingsIntent()
    fun batteryIntent(): Intent = status.batteryIntent()

    fun setDefaultAccount(accountId: String?) = settings.setDefaultAccount(accountId)
    fun setReviewMode(mode: ReviewMode) = settings.setReviewMode(mode)
    fun setDefaultCurrency(currency: String) = settings.setDefaultCurrency(currency)
    fun setDedupMinutes(minutes: Int) = settings.setDedupMinutes(minutes)
}
