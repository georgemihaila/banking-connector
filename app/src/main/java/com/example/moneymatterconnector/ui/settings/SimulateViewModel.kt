package com.example.moneymatterconnector.ui.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.moneymatterconnector.data.MonitoredApp
import com.example.moneymatterconnector.data.repository.AppRepository
import com.example.moneymatterconnector.data.repository.SimulationResult
import com.example.moneymatterconnector.data.repository.TransactionRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

/** The simulator page: the apps that can be simulated, and the outcome of the last run. */
data class SimulateUiState(
    val enabledApps: List<MonitoredApp> = emptyList(),
    val busy: Boolean = false,
    val result: SimulationResult? = null,
)

@HiltViewModel
class SimulateViewModel @Inject constructor(
    private val apps: AppRepository,
    private val transactions: TransactionRepository,
) : ViewModel() {

    private data class Run(val busy: Boolean = false, val result: SimulationResult? = null)

    private val run = MutableStateFlow(Run())

    val uiState: StateFlow<SimulateUiState> = combine(apps.monitored, run) { monitored, r ->
        SimulateUiState(
            enabledApps = monitored.filter { it.enabled },
            busy = r.busy,
            result = r.result,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), SimulateUiState())

    /** Runs the notification through the same steps as a captured one, and keeps the outcome. */
    fun simulate(app: MonitoredApp, title: String, text: String) {
        viewModelScope.launch {
            run.update { it.copy(busy = true) }
            try {
                val result = transactions.simulate(app, title, text)
                run.update { it.copy(result = result) }
            } finally {
                run.update { it.copy(busy = false) }
            }
        }
    }
}
