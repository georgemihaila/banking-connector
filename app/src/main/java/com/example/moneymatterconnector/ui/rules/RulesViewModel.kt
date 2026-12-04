package com.example.moneymatterconnector.ui.rules

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.moneymatterconnector.data.ParseRule
import com.example.moneymatterconnector.data.TxType
import com.example.moneymatterconnector.data.repository.AppRepository
import com.example.moneymatterconnector.data.repository.RuleRepository
import com.example.moneymatterconnector.data.repository.SettingsRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

/** What the Rules list shows: every rule, and the names to label and search each one by. */
data class RulesUiState(
    val rules: List<ParseRule> = emptyList(),
    /** Package name to app name: from the monitored list, else the installed app, else the package name. */
    val appLabels: Map<String, String> = emptyMap(),
    /** Category id to name, for the active destination. */
    val categoryNames: Map<String, String> = emptyMap(),
    /** Account id to name, for the active destination. */
    val accountNames: Map<String, String> = emptyMap(),
)

/** The rules of one app, shown under one header in the Rules list. */
data class RuleGroup(val packageName: String, val label: String, val rules: List<ParseRule>)

@HiltViewModel
class RulesViewModel @Inject constructor(
    private val rules: RuleRepository,
    private val apps: AppRepository,
    private val settings: SettingsRepository,
) : ViewModel() {

    val uiState: StateFlow<RulesUiState> = combine(rules.all, apps.monitored, settings.state) { all, monitored, s ->
        val monitoredLabels = monitored.associate { it.packageName to it.label }
        RulesUiState(
            rules = all,
            appLabels = all.map { it.packageName }.distinct().associateWith { pkg ->
                monitoredLabels[pkg] ?: apps.installedLabelOrNull(pkg) ?: pkg
            },
            categoryNames = s.categories.associate { it.id to it.name },
            accountNames = s.accounts.associate { it.id to it.name },
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), RulesUiState())

    fun setEnabled(rule: ParseRule, enabled: Boolean) = viewModelScope.launch { rules.setEnabled(rule, enabled) }

    fun delete(rule: ParseRule) = viewModelScope.launch { rules.delete(rule) }

    fun setEnabledSelected(ids: Set<Long>, enabled: Boolean) = viewModelScope.launch { rules.setEnabledIn(ids, enabled) }

    fun deleteSelected(ids: Set<Long>) = viewModelScope.launch { rules.deleteIn(ids) }
}

/** Groups [rules] by app. Groups are sorted by label, then package name; rules keep their order inside a group. */
fun groupRulesByApp(rules: List<ParseRule>, appLabels: Map<String, String>): List<RuleGroup> =
    rules.groupBy { it.packageName }
        .map { (pkg, group) -> RuleGroup(pkg, appLabels[pkg] ?: pkg, group) }
        .sortedWith(compareBy({ it.label.lowercase() }, { it.packageName }))

/**
 * The rules that match [query]. Every word of the query must appear, ignoring case, in one of the rule's details:
 * its pattern, app label or package, category, account, transfer destination, or type. A blank query matches all.
 */
fun filterRules(
    rules: List<ParseRule>,
    query: String,
    state: RulesUiState,
    typeLabels: Map<TxType, String>,
): List<ParseRule> {
    val words = query.trim().lowercase().split(Regex("\\s+")).filter { it.isNotEmpty() }
    if (words.isEmpty()) return rules
    return rules.filter { rule ->
        val details = listOfNotNull(
            rule.pattern,
            rule.packageName,
            state.appLabels[rule.packageName],
            rule.categoryId?.let { state.categoryNames[it] },
            rule.accountId?.let { state.accountNames[it] },
            rule.transferAccountId?.let { state.accountNames[it] },
            typeLabels[rule.type],
            rule.type.name,
        ).joinToString("\n").lowercase()
        words.all { it in details }
    }
}
