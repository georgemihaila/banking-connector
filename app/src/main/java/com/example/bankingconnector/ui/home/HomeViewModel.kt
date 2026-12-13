package com.example.bankingconnector.ui.home

import android.content.Intent
import java.io.IOException
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.bankingconnector.data.CapturedNotification
import com.example.bankingconnector.data.TransactionRecord
import com.example.bankingconnector.data.repository.DeviceStatus
import com.example.bankingconnector.data.repository.PAGE_SIZE
import com.example.bankingconnector.data.repository.limitToReach
import com.example.bankingconnector.data.repository.ServerStatus
import com.example.bankingconnector.data.repository.DestinationStatusRepository
import com.example.bankingconnector.destination.DestinationText
import com.example.bankingconnector.destination.DestinationType
import com.example.bankingconnector.data.repository.SettingsRepository
import com.example.bankingconnector.data.repository.TransactionRepository
import com.example.bankingconnector.net.Category
import com.example.bankingconnector.ui.PermissionState
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject
import com.example.bankingconnector.data.repository.DeleteOutcome

data class HomeUiState(
    /** False until the first read of the stored notifications, so the list can show placeholders meanwhile. */
    val loaded: Boolean = false,
    /** The notifications loaded so far, most recent first. */
    val recent: List<CapturedNotification> = emptyList(),
    /** Whether more notifications are stored beyond [recent]. */
    val recentHasMore: Boolean = false,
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

    /** How many notifications the list loads. It grows a page at a time as the user scrolls. */
    private val recentLimit = MutableStateFlow(PAGE_SIZE)

    private class RecentView(
        val recent: List<CapturedNotification>,
        val transactionsById: Map<Long, TransactionRecord>,
        val hasMore: Boolean,
    )

    /** The loaded notifications, and the transactions they produced. Only those are read, not the whole history. */
    private val recentView: Flow<RecentView> = recentLimit.flatMapLatest { limit ->
        transactions.recentNotifications(limit).flatMapLatest { recent ->
            transactions.transactionsByIds(recent.mapNotNull { it.transactionId }).map { txs ->
                RecentView(recent, txs.associateBy { it.id }, hasMore = recent.size >= limit)
            }
        }
    }

    private val content = combine(
        recentView,
        transactions.pending,
        transactions.queueCount,
        settings.state,
    ) { view, pending, queued, s ->
        HomeUiState(
            loaded = true,
            recent = view.recent,
            recentHasMore = view.hasMore,
            transactionsById = view.transactionsById,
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

    /**
     * Loads the next page of notifications. [shown] is how many the list shows now: a page is added only when the
     * list has caught up with what was asked for, so repeated calls for one page do nothing extra.
     */
    fun loadMoreNotifications(shown: Int) = recentLimit.update { if (shown >= it) it + PAGE_SIZE else it }

    /** Loads far enough back for the notification with [id] to be in the list, for a notification opened from a message. */
    fun revealNotification(id: Long) = viewModelScope.launch {
        val rank = transactions.notificationRank(id)
        recentLimit.update { limitToReach(rank, it) }
    }

    /** Checks the active destination now. The Home page calls this while it is on screen. */
    suspend fun refreshServer() = servers.check()

    /** Sets a transaction's category. With [alsoRule], the rule that produced it gets the same category too. */
    fun onSetCategory(tx: TransactionRecord, categoryId: String?, alsoRule: Boolean) {
        viewModelScope.launch { transactions.setCategory(tx, categoryId, alsoRule) }
    }

    fun canDeleteRemotely(tx: TransactionRecord): Boolean = transactions.canDeleteRemotely(tx)

    /**
     * Runs a notification that needs attention through the processor again. [onDone] gets the notification as it is
     * stored now, or null when Claude could not be reached.
     */
    fun onRetryNotification(id: Long, onDone: (CapturedNotification?) -> Unit) = viewModelScope.launch {
        val fresh = try {
            transactions.retryNotification(id)
        } catch (e: IOException) {
            null
        }
        onDone(fresh)
    }

    /** Marks a notification that needs attention as ignored. [onDone] gets it as it is stored now. */
    fun onIgnoreNotification(id: Long, onDone: (CapturedNotification?) -> Unit) = viewModelScope.launch {
        onDone(transactions.ignoreNotification(id))
    }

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
