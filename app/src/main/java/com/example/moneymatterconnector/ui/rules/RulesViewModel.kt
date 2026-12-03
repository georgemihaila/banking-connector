package com.example.moneymatterconnector.ui.rules

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.moneymatterconnector.data.ParseRule
import com.example.moneymatterconnector.data.repository.AppRepository
import com.example.moneymatterconnector.data.repository.RuleRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

/** What the Rules list shows: every rule, and the app name to label each one with. */
data class RulesUiState(
    val rules: List<ParseRule> = emptyList(),
    /** Package name to app name, from the monitored list, or from the installed app when it is not monitored. */
    val appLabels: Map<String, String> = emptyMap(),
)

@HiltViewModel
class RulesViewModel @Inject constructor(
    private val rules: RuleRepository,
    private val apps: AppRepository,
) : ViewModel() {

    val uiState: StateFlow<RulesUiState> = combine(rules.all, apps.monitored) { all, monitored ->
        val monitoredLabels = monitored.associate { it.packageName to it.label }
        RulesUiState(
            rules = all,
            appLabels = all.map { it.packageName }.distinct().associateWith { pkg ->
                monitoredLabels[pkg] ?: apps.installedLabel(pkg)
            },
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), RulesUiState())

    fun setEnabled(rule: ParseRule, enabled: Boolean) = viewModelScope.launch { rules.setEnabled(rule, enabled) }

    fun delete(rule: ParseRule) = viewModelScope.launch { rules.delete(rule) }

    fun setEnabledSelected(ids: Set<Long>, enabled: Boolean) = viewModelScope.launch { rules.setEnabledIn(ids, enabled) }

    fun deleteSelected(ids: Set<Long>) = viewModelScope.launch { rules.deleteIn(ids) }
}
