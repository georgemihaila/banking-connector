package com.example.moneymatterconnector.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.moneymatterconnector.data.TxState
import com.example.moneymatterconnector.data.repository.TransactionRepository
import com.example.moneymatterconnector.ui.navigation.OpenTarget
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import javax.inject.Inject

/** App-wide state for the navigation shell: how many transactions are waiting for review, for the Outbox badge. */
@HiltViewModel
class MainViewModel @Inject constructor(
    private val transactions: TransactionRepository,
) : ViewModel() {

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
