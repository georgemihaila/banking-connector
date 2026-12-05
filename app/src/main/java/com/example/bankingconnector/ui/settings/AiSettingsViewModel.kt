package com.example.bankingconnector.ui.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.bankingconnector.data.ClaudeUsageDao
import com.example.bankingconnector.data.ModelUsageTotal
import com.example.bankingconnector.data.Settings
import com.example.bankingconnector.data.repository.SettingsRepository
import com.example.bankingconnector.net.AiProvider
import com.example.bankingconnector.net.ClaudePricing
import com.example.bankingconnector.net.ClaudePrompts
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.ZoneId
import javax.inject.Inject

/**
 * The AI page: which service answers the unmatched notifications, each service's key and model, the custom address,
 * the two instructions being edited, and whether the keys are shown.
 */
data class AiSettingsUiState(
    val provider: AiProvider,
    val claudeKey: String,
    val claudeModel: String,
    val openAiKey: String,
    val openAiModel: String,
    val customUrl: String,
    val customKey: String,
    val customModel: String,
    val systemPrompt: String,
    val regexPrompt: String,
    val showKey: Boolean = false,
    /** Set when the custom address does not start with http:// or https://, so the save was refused. */
    val customUrlInvalid: Boolean = false,
)

/** One model's use over a period. [costUsd] is null when the model has no price in [ClaudePricing]. */
data class UsageLine(
    val model: String,
    val calls: Int,
    val inputTokens: Long,
    val outputTokens: Long,
    val costUsd: Double?,
)

/** Each model's use over one period. [totalUsd] is set only when every model in it has a price. */
data class UsagePeriod(val lines: List<UsageLine>) {
    val totalUsd: Double? =
        if (lines.isNotEmpty() && lines.all { it.costUsd != null }) lines.sumOf { it.costUsd ?: 0.0 } else null
}

/** The AI usage shown on the page: today, and this calendar month. */
data class AiUsageUiState(val today: UsagePeriod, val thisMonth: UsagePeriod) {
    companion object {
        val EMPTY = AiUsageUiState(UsagePeriod(emptyList()), UsagePeriod(emptyList()))
    }
}

/** Turns the per-model totals from the database into lines with their estimated cost. */
internal fun List<ModelUsageTotal>.toUsagePeriod(): UsagePeriod = UsagePeriod(
    map { t ->
        UsageLine(
            model = t.model,
            calls = t.calls,
            inputTokens = t.inputTokens,
            outputTokens = t.outputTokens,
            costUsd = ClaudePricing.cost(t.model, t.inputTokens, t.outputTokens),
        )
    },
)

@HiltViewModel
class AiSettingsViewModel @Inject constructor(
    private val settings: SettingsRepository,
    private val claudeUsage: ClaudeUsageDao,
) : ViewModel() {

    /** Usage since the start of today and of this month, in the phone's time zone. Set when the page opens. */
    val usage: StateFlow<AiUsageUiState> = combine(
        claudeUsage.totalsSince(startOfDay(LocalDate.now())),
        claudeUsage.totalsSince(startOfDay(LocalDate.now().withDayOfMonth(1))),
    ) { today, month -> AiUsageUiState(today.toUsagePeriod(), month.toUsagePeriod()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), AiUsageUiState.EMPTY)

    private val form = MutableStateFlow(
        settings.state.value.let {
            AiSettingsUiState(
                provider = AiProvider.fromStored(it.aiProvider),
                claudeKey = it.claudeKey,
                claudeModel = it.claudeModel,
                openAiKey = it.openAiKey,
                openAiModel = it.openAiModel,
                customUrl = it.customUrl,
                customKey = it.customKey,
                customModel = it.customModel,
                systemPrompt = it.claudeSystemPrompt,
                regexPrompt = it.claudeRegexPrompt,
            )
        },
    )
    val uiState: StateFlow<AiSettingsUiState> = form.asStateFlow()

    private val savedEvents = Channel<Unit>(Channel.BUFFERED)

    /** Emits after a save; the screen then goes back. */
    val saved: Flow<Unit> = savedEvents.receiveAsFlow()

    fun onProviderChange(provider: AiProvider) =
        form.update { it.copy(provider = provider, customUrlInvalid = false) }

    fun onClaudeKeyChange(key: String) = form.update { it.copy(claudeKey = key) }
    fun onClaudeModelChange(model: String) = form.update { it.copy(claudeModel = model) }
    fun onOpenAiKeyChange(key: String) = form.update { it.copy(openAiKey = key) }
    fun onOpenAiModelChange(model: String) = form.update { it.copy(openAiModel = model) }
    fun onCustomUrlChange(url: String) = form.update { it.copy(customUrl = url, customUrlInvalid = false) }
    fun onCustomKeyChange(key: String) = form.update { it.copy(customKey = key) }
    fun onCustomModelChange(model: String) = form.update { it.copy(customModel = model) }
    fun onSystemPromptChange(text: String) = form.update { it.copy(systemPrompt = text) }
    fun onRegexPromptChange(text: String) = form.update { it.copy(regexPrompt = text) }
    fun onResetSystemPrompt() = form.update { it.copy(systemPrompt = ClaudePrompts.SYSTEM) }
    fun onResetRegexPrompt() = form.update { it.copy(regexPrompt = ClaudePrompts.REGEX) }
    fun onToggleShowKey() = form.update { it.copy(showKey = !it.showKey) }

    /** Clears the counts on this phone. The provider's own console or bill is unaffected. */
    fun resetUsage() {
        viewModelScope.launch { claudeUsage.clear() }
    }

    fun save() {
        val f = form.value
        val url = f.customUrl.trim()
        // A custom address without a web scheme would make every call fail, so the save is refused.
        if (f.provider == AiProvider.CUSTOM && !url.startsWith("http://") && !url.startsWith("https://")) {
            form.update { it.copy(customUrlInvalid = true) }
            return
        }
        settings.saveAi(
            provider = f.provider.name,
            claudeKey = f.claudeKey.trim(),
            // A blank model would make every Claude call fail, so it falls back to the default.
            claudeModel = f.claudeModel.ifBlank { Settings.DEFAULT_MODEL },
            openAiKey = f.openAiKey.trim(),
            openAiModel = f.openAiModel.trim(),
            customUrl = url,
            customKey = f.customKey.trim(),
            customModel = f.customModel.trim(),
            // A blank prompt would send the model no instructions at all, so it falls back to the default.
            systemPrompt = f.systemPrompt.ifBlank { ClaudePrompts.SYSTEM },
            regexPrompt = f.regexPrompt.ifBlank { ClaudePrompts.REGEX },
        )
        savedEvents.trySend(Unit)
    }

    private companion object {
        /** Epoch millis at the start of [date] in the phone's time zone. */
        fun startOfDay(date: LocalDate): Long =
            date.atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
    }
}
