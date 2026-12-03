package com.example.moneymatterconnector.ui.settings

import androidx.lifecycle.ViewModel
import com.example.moneymatterconnector.data.repository.SettingsRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import javax.inject.Inject

/** The Claude page: the key and model being edited, and whether the key is shown. */
data class ClaudeSettingsUiState(
    val key: String,
    val model: String,
    val showKey: Boolean = false,
)

@HiltViewModel
class ClaudeSettingsViewModel @Inject constructor(
    private val settings: SettingsRepository,
) : ViewModel() {

    private val form = MutableStateFlow(
        settings.state.value.let { ClaudeSettingsUiState(key = it.claudeKey, model = it.claudeModel) },
    )
    val uiState: StateFlow<ClaudeSettingsUiState> = form.asStateFlow()

    private val savedEvents = Channel<Unit>(Channel.BUFFERED)

    /** Emits after a save; the screen then goes back. */
    val saved: Flow<Unit> = savedEvents.receiveAsFlow()

    fun onKeyChange(key: String) = form.update { it.copy(key = key) }
    fun onModelChange(model: String) = form.update { it.copy(model = model) }
    fun onToggleShowKey() = form.update { it.copy(showKey = !it.showKey) }

    fun save() {
        val f = form.value
        settings.saveClaude(f.key, f.model)
        savedEvents.trySend(Unit)
    }
}
