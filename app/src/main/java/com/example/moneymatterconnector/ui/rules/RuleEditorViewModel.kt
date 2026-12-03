package com.example.moneymatterconnector.ui.rules

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import com.example.moneymatterconnector.data.MonitoredApp
import com.example.moneymatterconnector.data.ParseRule
import com.example.moneymatterconnector.data.TxType
import com.example.moneymatterconnector.data.repository.AppRepository
import com.example.moneymatterconnector.data.repository.RuleRepository
import com.example.moneymatterconnector.data.repository.SettingsRepository
import com.example.moneymatterconnector.domain.RuleEngine
import com.example.moneymatterconnector.net.Account
import com.example.moneymatterconnector.net.Category
import com.example.moneymatterconnector.pipeline.RulePreview
import com.example.moneymatterconnector.pipeline.RuleRequest
import com.example.moneymatterconnector.ui.navigation.RuleEditorRoute
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

/** The rule page: loading, a rule that is gone, editing an existing rule, or the add flow. */
sealed interface RuleEditorUiState {
    /** The rule list has not arrived yet. */
    data object Loading : RuleEditorUiState

    /** The rule id in the route does not match any rule. */
    data object NotFound : RuleEditorUiState

    data class Editing(
        val rule: ParseRule,
        val appLabel: String,
        val categories: List<Category>,
        val accounts: List<Account>,
    ) : RuleEditorUiState

    /** The add flow. [preview] is set once Claude has proposed a regex for review. */
    data class Adding(
        val apps: List<MonitoredApp>,
        val categories: List<Category>,
        val accounts: List<Account>,
        val busy: Boolean,
        val preview: RulePreview?,
    ) : RuleEditorUiState
}

/** Outcome of trying a rule against the user's sample notification. */
sealed interface SampleCheck {
    data object InvalidPattern : SampleCheck
    data object NoMatch : SampleCheck
    data object NoAmount : SampleCheck
    data class AmountFound(val amount: String) : SampleCheck
    data object MatchesIgnored : SampleCheck
}

/** Whether the rule can be saved: a valid regex, an amount group when money moves, and a destination for transfers. */
internal fun canSaveRule(pattern: String, type: TxType, transferAccountId: String?): Boolean {
    val needsAmount = type != TxType.IGNORE
    return pattern.isNotBlank() && RuleEngine.isValid(pattern) &&
        (!needsAmount || hasAmountGroup(pattern)) &&
        (type != TxType.TRANSFER || transferAccountId != null)
}

/** True when the pattern names the amount group that every money-moving rule needs. */
internal fun hasAmountGroup(pattern: String): Boolean = pattern.contains("(?<amount>")

/** Tries [pattern] on [sample]. Returns null while the sample is blank, so there is nothing to report. */
internal fun checkSample(pattern: String, type: TxType, sample: String): SampleCheck? {
    if (sample.isBlank()) return null
    if (!RuleEngine.isValid(pattern)) return SampleCheck.InvalidPattern
    val groups = RuleEngine.match(pattern, sample) ?: return SampleCheck.NoMatch
    val needsAmount = type != TxType.IGNORE
    return when {
        needsAmount && groups["amount"] == null -> SampleCheck.NoAmount
        needsAmount -> SampleCheck.AmountFound(groups["amount"].orEmpty())
        else -> SampleCheck.MatchesIgnored
    }
}

@HiltViewModel
class RuleEditorViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val rules: RuleRepository,
    private val apps: AppRepository,
    private val settings: SettingsRepository,
) : ViewModel() {

    /** Null for the add flow; the id of the rule being edited otherwise. */
    private val ruleId: Long? = savedStateHandle.toRoute<RuleEditorRoute>().ruleId

    private data class Draft(val busy: Boolean = false, val preview: RulePreview? = null)

    private val draft = MutableStateFlow(Draft())

    private val savedEvents = Channel<Unit>(Channel.BUFFERED)

    /** Emits once a rule has been saved; the screen then goes back. */
    val saved: Flow<Unit> = savedEvents.receiveAsFlow()

    val uiState: StateFlow<RuleEditorUiState> = combine(rules.all, apps.monitored, settings.state, draft) { all, monitored, s, d ->
        if (ruleId == null) {
            RuleEditorUiState.Adding(
                apps = monitored.filter { it.enabled },
                categories = s.categories,
                accounts = s.accounts,
                busy = d.busy,
                preview = d.preview,
            )
        } else {
            val rule = all.firstOrNull { it.id == ruleId }
            when {
                rule != null -> RuleEditorUiState.Editing(
                    rule = rule,
                    appLabel = monitored.firstOrNull { it.packageName == rule.packageName }?.label
                        ?: apps.installedLabel(rule.packageName),
                    categories = s.categories,
                    accounts = s.accounts,
                )
                all.isEmpty() -> RuleEditorUiState.Loading
                else -> RuleEditorUiState.NotFound
            }
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), RuleEditorUiState.Loading)

    /** Saves the edited rule. */
    fun updateRule(rule: ParseRule) = viewModelScope.launch {
        rules.update(rule)
        savedEvents.send(Unit)
    }

    /** Asks Claude to propose a rule for the example in [request]. The result shows as the preview. */
    fun suggest(request: RuleRequest) = viewModelScope.launch {
        draft.update { it.copy(busy = true) }
        try {
            val preview = rules.suggest(request)
            draft.update { it.copy(preview = preview) }
        } finally {
            draft.update { it.copy(busy = false) }
        }
    }

    /** Back from the review goes to the form. */
    fun clearPreview() = draft.update { it.copy(preview = null) }

    /** Saves the reviewed proposal as a new rule. */
    fun saveProposal(preview: RulePreview) = viewModelScope.launch {
        rules.save(preview)
        savedEvents.send(Unit)
    }
}
