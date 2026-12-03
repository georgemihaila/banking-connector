package com.example.moneymatterconnector.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.moneymatterconnector.data.repository.TransactionRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import javax.inject.Inject

/** App-wide state for the navigation shell: how many transactions are waiting for review, for the Inbox badge. */
@HiltViewModel
class MainViewModel @Inject constructor(
    transactions: TransactionRepository,
) : ViewModel() {

    val pendingCount: StateFlow<Int> = transactions.pending
        .map { it.size }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), 0)
}
