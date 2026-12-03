package com.example.moneymatterconnector.ui.settings

import androidx.lifecycle.ViewModel
import com.example.moneymatterconnector.data.Settings
import com.example.moneymatterconnector.data.repository.SettingsRepository
import com.example.moneymatterconnector.net.ClaudePrompts
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import javax.inject.Inject

/** The Claude page: the key, model and the two instructions being edited, and whether the key is shown. */
data class ClaudeSettingsUiState(
    val key: String,
    val model: String,
    val systemPrompt: String,
    val regexPrompt: String,
    val showKey: Boolean = false,
)

@HiltViewModel
class ClaudeSettingsViewModel @Inject constructor(
    private val settings: SettingsRepository,
) : ViewModel() {

    private val form = MutableStateFlow(
        settings.state.value.let {
            ClaudeSettingsUiState(
                key = it.claudeKey,
                model = it.claudeModel,
                systemPrompt = it.claudeSystemPrompt,
                regexPrompt = it.claudeRegexPrompt,
            )
        },
    )
    val uiState: StateFlow<ClaudeSettingsUiState> = form.asStateFlow()

    private val savedEvents = Channel<Unit>(Channel.BUFFERED)

    /** Emits after a save; the screen then goes back. */
    val saved: Flow<Unit> = savedEvents.receiveAsFlow()

    fun onKeyChange(key: String) = form.update { it.copy(key = key) }
    fun onModelChange(model: String) = form.update { it.copy(model = model) }
    fun onSystemPromptChange(text: String) = form.update { it.copy(systemPrompt = text) }
    fun onRegexPromptChange(text: String) = form.update { it.copy(regexPrompt = text) }
    fun onResetSystemPrompt() = form.update { it.copy(systemPrompt = ClaudePrompts.SYSTEM) }
    fun onResetRegexPrompt() = form.update { it.copy(regexPrompt = ClaudePrompts.REGEX) }
    fun onToggleShowKey() = form.update { it.copy(showKey = !it.showKey) }

    fun save() {
        val f = form.value
        settings.saveClaude(
            key = f.key,
            // A blank model would make every Claude call fail, so it falls back to the default.
            model = f.model.ifBlank { Settings.DEFAULT_MODEL },
            // A blank prompt would send Claude no instructions at all, so it falls back to the default.
            systemPrompt = f.systemPrompt.ifBlank { ClaudePrompts.SYSTEM },
            regexPrompt = f.regexPrompt.ifBlank { ClaudePrompts.REGEX },
        )
        savedEvents.trySend(Unit)
    }
}
