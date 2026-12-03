package com.example.moneymatterconnector.ui.settings

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ExperimentalMaterial3Api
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
import com.example.moneymatterconnector.R
import com.example.moneymatterconnector.ui.components.FormColumn
import com.example.moneymatterconnector.net.ClaudeModels
import com.example.moneymatterconnector.ui.components.MutedText
import com.example.moneymatterconnector.ui.components.PasswordField
import com.example.moneymatterconnector.ui.components.PickerField
import com.example.moneymatterconnector.ui.components.SaveAction
import com.example.moneymatterconnector.ui.components.SubPageScaffold

/** The Anthropic key, the model, and the two instructions Claude gets with each notification. */
@Composable
fun ClaudeSettingsScreen(vm: ClaudeSettingsViewModel = hiltViewModel(), onBack: () -> Unit) {
    val state by vm.uiState.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) { vm.saved.collect { onBack() } }
    ClaudeSettingsContent(
        state = state,
        onKeyChange = vm::onKeyChange,
        onModelChange = vm::onModelChange,
        onSystemPromptChange = vm::onSystemPromptChange,
        onRegexPromptChange = vm::onRegexPromptChange,
        onResetSystemPrompt = vm::onResetSystemPrompt,
        onResetRegexPrompt = vm::onResetRegexPrompt,
        onToggleShowKey = vm::onToggleShowKey,
        onSave = vm::save,
        onBack = onBack,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ClaudeSettingsContent(
    state: ClaudeSettingsUiState,
    onKeyChange: (String) -> Unit,
    onModelChange: (String) -> Unit,
    onSystemPromptChange: (String) -> Unit,
    onRegexPromptChange: (String) -> Unit,
    onResetSystemPrompt: () -> Unit,
    onResetRegexPrompt: () -> Unit,
    onToggleShowKey: () -> Unit,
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
        }
    }
}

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
