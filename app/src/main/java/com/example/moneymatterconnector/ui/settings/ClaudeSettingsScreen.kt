package com.example.moneymatterconnector.ui.settings

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.moneymatterconnector.R
import com.example.moneymatterconnector.ui.components.FormColumn
import com.example.moneymatterconnector.ui.components.PasswordField
import com.example.moneymatterconnector.ui.components.SaveAction
import com.example.moneymatterconnector.ui.components.SubPageScaffold

/** The Anthropic key and model used to classify notifications that no rule matches yet. */
@Composable
fun ClaudeSettingsScreen(vm: ClaudeSettingsViewModel = hiltViewModel(), onBack: () -> Unit) {
    val state by vm.uiState.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) { vm.saved.collect { onBack() } }
    ClaudeSettingsContent(
        state = state,
        onKeyChange = vm::onKeyChange,
        onModelChange = vm::onModelChange,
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
            Text(
                stringResource(R.string.settings_claude_hint),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            PasswordField(
                value = state.key,
                onValueChange = onKeyChange,
                label = stringResource(R.string.settings_claude_key),
                visible = state.showKey,
                onToggleVisible = onToggleShowKey,
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = state.model,
                onValueChange = onModelChange,
                label = { Text(stringResource(R.string.settings_claude_model)) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}
