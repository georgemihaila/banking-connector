package com.example.moneymatterconnector.ui.destinations

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.moneymatterconnector.data.repository.DestinationStatusRepository
import com.example.moneymatterconnector.destination.DestinationRegistry
import com.example.moneymatterconnector.destination.DestinationSettings
import com.example.moneymatterconnector.destination.DestinationText
import com.example.moneymatterconnector.destination.DestinationType
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

/** One line of the Destinations list. */
data class DestinationRow(
    val type: DestinationType,
    val name: String,
    /** Every required field is saved, so the destination can be made active. */
    val configured: Boolean,
    val active: Boolean,
)

data class DestinationsUiState(
    val active: DestinationType = DestinationType.MONEYMATTER,
    val rows: List<DestinationRow> = emptyList(),
)

/** The Destinations list: which destination is active, and which ones are set up. */
@HiltViewModel
class DestinationsViewModel @Inject constructor(
    private val settings: DestinationSettings,
    private val registry: DestinationRegistry,
    private val status: DestinationStatusRepository,
    private val text: DestinationText,
) : ViewModel() {

    private val state = MutableStateFlow(build(settings.activeDestination))
    val uiState: StateFlow<DestinationsUiState> = state.asStateFlow()

    /** Re-reads the saved state; called when the screen comes back from a destination's own page. */
    fun onResume() {
        state.value = build(settings.activeDestination)
    }

    /**
     * Makes [type] the active destination, if it is set up. The other destinations' saved values and picks are
     * not touched. Then the Home status is checked again.
     */
    fun setActive(type: DestinationType) {
        if (!registry.isConfigured(type)) return
        settings.activeDestination = type
        state.value = build(type)
        viewModelScope.launch { status.check() }
    }

    private fun build(active: DestinationType) = DestinationsUiState(
        active = active,
        rows = DestinationType.entries.map { type ->
            DestinationRow(
                type = type,
                name = text.nameOf(type),
                configured = registry.isConfigured(type),
                active = type == active,
            )
        },
    )
}
