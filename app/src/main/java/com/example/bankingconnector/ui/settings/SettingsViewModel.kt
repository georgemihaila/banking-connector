package com.example.bankingconnector.ui.settings

import android.content.Intent
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.bankingconnector.data.ReviewMode
import com.example.bankingconnector.data.ThemeMode
import com.example.bankingconnector.data.repository.CatalogRepository
import com.example.bankingconnector.data.repository.DestinationStatusRepository
import com.example.bankingconnector.data.repository.DeviceStatus
import com.example.bankingconnector.data.repository.ServerStatus
import com.example.bankingconnector.data.repository.SettingsRepository
import com.example.bankingconnector.data.repository.SettingsSnapshot
import com.example.bankingconnector.net.AiProvider
import com.example.bankingconnector.destination.DestinationText
import com.example.bankingconnector.destination.DestinationType
import com.example.bankingconnector.net.Account
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

/** The settings list: the saved values, and whether the system permissions it links to are on. */
data class SettingsUiState(
    /** The active destination's name and whether it is set up and reachable, for the Destination row. */
    val destinationName: String,
    val destinationType: DestinationType,
    val destinationConfigured: Boolean,
    val destinationStatus: ServerStatus,
    /** Hidden for a destination with no accounts (for example a CSV file), unless accounts were loaded. */
    val showDefaultAccount: Boolean,
    val accounts: List<Account>,
    val defaultAccountId: String?,
    val hasAi: Boolean,
    /** The provider's label and model, for the AI row, such as "OpenAI · gpt-5". */
    val aiSummary: String,
    val reviewMode: ReviewMode,
    val currency: String,
    val dedupMinutes: Int,
    val listening: Boolean,
    val batteryOk: Boolean,
    val wallpaperColors: Boolean,
    val themeMode: ThemeMode,
)

private class DeviceState(val listening: Boolean, val batteryOk: Boolean)

private fun uiStateOf(s: SettingsSnapshot, d: DeviceState, name: String, status: ServerStatus) = SettingsUiState(
    destinationName = name,
    destinationType = s.activeDestination,
    destinationConfigured = s.activeConfigured,
    destinationStatus = status,
    showDefaultAccount = s.activeRequiresAccount || s.accounts.isNotEmpty(),
    accounts = s.accounts,
    defaultAccountId = s.defaultAccountId,
    hasAi = s.hasAi,
    aiSummary = aiSummaryOf(s),
    reviewMode = s.reviewMode,
    currency = s.defaultCurrency,
    dedupMinutes = s.dedupMinutes,
    listening = d.listening,
    batteryOk = d.batteryOk,
    wallpaperColors = s.wallpaperColors,
    themeMode = s.themeMode,
)

@HiltViewModel
class SettingsViewModel @Inject constructor(
    private val settings: SettingsRepository,
    private val status: DeviceStatus,
    private val destinationStatus: DestinationStatusRepository,
    private val text: DestinationText,
    private val catalog: CatalogRepository,
) : ViewModel() {

    private fun readDevice() = DeviceState(status.listenerEnabled(), status.batteryUnrestricted())

    private val device = MutableStateFlow(readDevice())

    val uiState: StateFlow<SettingsUiState> = combine(settings.state, device, destinationStatus.status) { s, d, check ->
        uiStateOf(s, d, text.nameOf(s.activeDestination), check)
    }.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5_000),
        uiStateOf(settings.state.value, device.value, text.nameOf(settings.state.value.activeDestination), destinationStatus.status.value),
    )

    /** Re-reads the permission checks; called when the screen comes back from system settings. */
    fun onResume() {
        device.value = readDevice()
    }

    fun listenerSettingsIntent(): Intent = status.listenerSettingsIntent()
    fun batteryIntent(): Intent = status.batteryIntent()

    fun setDefaultAccount(accountId: String?) = settings.setDefaultAccount(accountId)
    fun setReviewMode(mode: ReviewMode) = settings.setReviewMode(mode)
    fun setDefaultCurrency(currency: String) = settings.setDefaultCurrency(currency)
    /**
     * Re-reads the active destination's accounts, so an account archived since the last check is no longer offered.
     * Does nothing when the destination is not set up; a failed read keeps the list that is there.
     */
    fun refreshAccounts() {
        val s = settings.state.value
        if (!s.activeConfigured) return
        viewModelScope.launch { catalog.connect(s.activeDestination) }
    }

    fun setDedupMinutes(minutes: Int) = settings.setDedupMinutes(minutes)
    fun setWallpaperColors(enabled: Boolean) = settings.setWallpaperColors(enabled)
    fun setThemeMode(mode: ThemeMode) = settings.setThemeMode(mode)
}

/** The AI row's value: the chosen service and the model it uses. */
private fun aiSummaryOf(s: SettingsSnapshot): String = when (AiProvider.fromStored(s.aiProvider)) {
    AiProvider.CLAUDE -> "Claude · ${s.claudeModel}"
    AiProvider.OPENAI -> "OpenAI · ${s.openAiModel}"
    AiProvider.CUSTOM -> "Custom · ${s.customModel}"
}
