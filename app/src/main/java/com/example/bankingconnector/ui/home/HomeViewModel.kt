package com.example.bankingconnector.ui.home

import android.content.Intent
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.bankingconnector.data.CapturedNotification
import com.example.bankingconnector.data.TransactionRecord
import com.example.bankingconnector.data.repository.DeviceStatus
import com.example.bankingconnector.data.repository.ServerStatus
import com.example.bankingconnector.data.repository.DestinationStatusRepository
import com.example.bankingconnector.destination.DestinationText
import com.example.bankingconnector.destination.DestinationType
import com.example.bankingconnector.data.repository.SettingsRepository
import com.example.bankingconnector.data.repository.TransactionRepository
import com.example.bankingconnector.net.Category
import com.example.bankingconnector.ui.PermissionState
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject
import com.example.bankingconnector.data.repository.DeleteOutcome

data class HomeUiState(
    val recent: List<CapturedNotification> = emptyList(),
    val transactionsById: Map<Long, TransactionRecord> = emptyMap(),
    val pendingCount: Int = 0,
    val queuedCount: Int = 0,
    val categories: List<Category> = emptyList(),
    val lastCapturedAt: Long = 0L,
    val lastConnectedAt: Long = 0L,
    val permissions: PermissionState,
    /** Whether the active destination can be used, from the last check. */
    val server: ServerStatus = ServerStatus.Unknown,
    /** The name of the active destination, for the status line. */
    val destinationName: String = "",
    /** The active destination's type, for its icon next to the status line. */
    val destinationType: DestinationType = DestinationType.MONEYMATTER,
)

@HiltViewModel
class HomeViewModel @Inject constructor(
    private val transactions: TransactionRepository,
    private val settings: SettingsRepository,
    private val device: DeviceStatus,
    private val servers: DestinationStatusRepository,
    private val text: DestinationText,
) : ViewModel() {

    /** Bumped whenever the app comes back to the foreground, so permission status is read again. */
    private val resumes = MutableStateFlow(0)

    private val content = combine(
        transactions.recentNotifications,
        transactions.all,
        transactions.pending,
        transactions.queueCount,
        settings.state,
    ) { recent, all, pending, queued, s ->
        HomeUiState(
            recent = recent,
            transactionsById = all.associateBy { it.id },
            pendingCount = pending.size,
            queuedCount = queued,
            categories = s.categories,
            lastConnectedAt = s.lastConnectedAt,
            permissions = readPermissions(),
            destinationName = text.nameOf(s.activeDestination),
            destinationType = s.activeDestination,
        )
    }

    val uiState: StateFlow<HomeUiState> = combine(content, resumes, settings.lastCapturedAt, servers.status) {
            state, _, captured, server ->
        state.copy(lastCapturedAt = captured, permissions = readPermissions(), server = server)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), HomeUiState(permissions = readPermissions()))

    fun onResume() = resumes.update { it + 1 }

    /** Checks the active destination now. The Home page calls this while it is on screen. */
    suspend fun refreshServer() = servers.check()

    /** Sets a transaction's category. With [alsoRule], the rule that produced it gets the same category too. */
    fun onSetCategory(tx: TransactionRecord, categoryId: String?, alsoRule: Boolean) {
        viewModelScope.launch { transactions.setCategory(tx, categoryId, alsoRule) }
    }

    fun canDeleteRemotely(tx: TransactionRecord): Boolean = transactions.canDeleteRemotely(tx)

    /** Deletes the chosen notifications and their transactions, from the destination too when [remote]. */
    fun deleteNotifications(ids: Set<Long>, remote: Boolean, onResult: (DeleteOutcome) -> Unit) {
        viewModelScope.launch { onResult(transactions.deleteNotifications(ids, remote)) }
    }

    fun listenerSettingsIntent(): Intent = device.listenerSettingsIntent()
    fun batteryIntent(): Intent = device.batteryIntent()

    private fun readPermissions() = PermissionState(
        listener = device.listenerEnabled(),
        notifications = device.notificationsEnabled(),
        battery = device.batteryUnrestricted(),
        location = device.locationAllowed(),
    )
}
