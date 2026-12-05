package com.example.bankingconnector.ui.settings

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.bankingconnector.R
import com.example.bankingconnector.ui.components.FormColumn
import com.example.bankingconnector.net.ClaudeModels
import com.example.bankingconnector.ui.components.MutedText
import com.example.bankingconnector.ui.components.PasswordField
import com.example.bankingconnector.ui.components.PickerField
import com.example.bankingconnector.ui.components.SaveAction
import com.example.bankingconnector.ui.components.SubPageScaffold
import java.text.NumberFormat
import java.util.Locale

/** The Anthropic key, the model, the two instructions Claude gets with each notification, and the usage on this phone. */
@Composable
fun ClaudeSettingsScreen(vm: ClaudeSettingsViewModel = hiltViewModel(), onBack: () -> Unit) {
    val state by vm.uiState.collectAsStateWithLifecycle()
    val usage by vm.usage.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) { vm.saved.collect { onBack() } }
    ClaudeSettingsContent(
        state = state,
        usage = usage,
        onKeyChange = vm::onKeyChange,
        onModelChange = vm::onModelChange,
        onSystemPromptChange = vm::onSystemPromptChange,
        onRegexPromptChange = vm::onRegexPromptChange,
        onResetSystemPrompt = vm::onResetSystemPrompt,
        onResetRegexPrompt = vm::onResetRegexPrompt,
        onToggleShowKey = vm::onToggleShowKey,
        onResetUsage = vm::resetUsage,
        onSave = vm::save,
        onBack = onBack,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ClaudeSettingsContent(
    state: ClaudeSettingsUiState,
    usage: ClaudeUsageUiState,
    onKeyChange: (String) -> Unit,
    onModelChange: (String) -> Unit,
    onSystemPromptChange: (String) -> Unit,
    onRegexPromptChange: (String) -> Unit,
    onResetSystemPrompt: () -> Unit,
    onResetRegexPrompt: () -> Unit,
    onToggleShowKey: () -> Unit,
    onResetUsage: () -> Unit,
    onSave: () -> Unit,
    onBack: () -> Unit,
) {
    SubPageScaffold(
        title = stringResource(R.string.settings_claude),
        onBack = onBack,
        actions = {
            SaveAction(onClick = onSave)
        },
    ) { padding ->
        FormColumn(padding) {
            MutedText(stringResource(R.string.settings_claude_hint))
            PasswordField(
                value = state.key,
                onValueChange = onKeyChange,
                label = stringResource(R.string.settings_claude_key),
                visible = state.showKey,
                onToggleVisible = onToggleShowKey,
                modifier = Modifier.fillMaxWidth(),
            )
            PickerField(
                label = stringResource(R.string.settings_claude_model),
                selectedId = state.model,
                options = ClaudeModels.options(state.model),
                onSelect = { id -> id?.let(onModelChange) },
            )
            MutedText(stringResource(R.string.settings_claude_prompt_hint))
            PromptField(
                value = state.systemPrompt,
                onValueChange = onSystemPromptChange,
                label = stringResource(R.string.settings_claude_system_prompt),
                onReset = onResetSystemPrompt,
            )
            PromptField(
                value = state.regexPrompt,
                onValueChange = onRegexPromptChange,
                label = stringResource(R.string.settings_claude_regex_prompt),
                onReset = onResetRegexPrompt,
            )
            UsageSection(usage = usage, onReset = onResetUsage)
        }
    }
}

/** What this phone has spent on Claude today and this month, by model, with the estimated cost. */
@Composable
private fun UsageSection(usage: ClaudeUsageUiState, onReset: () -> Unit) {
    Text(
        stringResource(R.string.settings_claude_usage),
        style = MaterialTheme.typography.titleSmall,
        modifier = Modifier.padding(top = 16.dp),
    )
    MutedText(stringResource(R.string.settings_claude_usage_hint))
    UsagePeriodBlock(stringResource(R.string.settings_claude_usage_today), usage.today)
    UsagePeriodBlock(stringResource(R.string.settings_claude_usage_month), usage.thisMonth)
    TextButton(onClick = onReset) {
        Text(stringResource(R.string.settings_claude_usage_reset))
    }
}

@Composable
private fun UsagePeriodBlock(title: String, period: UsagePeriod) {
    Text(title, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.padding(top = 8.dp))
    if (period.lines.isEmpty()) {
        MutedText(stringResource(R.string.settings_claude_usage_none))
    }
    period.lines.forEach { line ->
        val cost = line.costUsd?.let { stringResource(R.string.settings_claude_usage_cost, usd(it)) }
            ?: stringResource(R.string.settings_claude_usage_no_price)
        MutedText(
            stringResource(
                R.string.settings_claude_usage_line,
                line.model,
                count(line.calls.toLong()),
                count(line.inputTokens),
                count(line.outputTokens),
                cost,
            ),
        )
    }
    period.totalUsd?.let { total ->
        MutedText(stringResource(R.string.settings_claude_usage_total, usd(total)))
    }
}

/** A count with the phone's digit grouping, such as 12,400. */
private fun count(n: Long): String = NumberFormat.getIntegerInstance().format(n)

/** A dollar amount to two decimals, or four below a cent so a tiny cost does not read as zero. */
private fun usd(amount: Double): String =
    if (amount < 0.01) String.format(Locale.getDefault(), "%.4f", amount)
    else String.format(Locale.getDefault(), "%.2f", amount)

/** A multi-line instruction box with a button that puts its default text back. */
@Composable
private fun PromptField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    onReset: () -> Unit,
) {
    Column(Modifier.fillMaxWidth()) {
        OutlinedTextField(
            value = value,
            onValueChange = onValueChange,
            label = { Text(label) },
            minLines = 6,
            modifier = Modifier.fillMaxWidth(),
        )
        TextButton(onClick = onReset, modifier = Modifier.padding(top = 4.dp)) {
            Text(stringResource(R.string.settings_claude_prompt_reset))
        }
    }
}
