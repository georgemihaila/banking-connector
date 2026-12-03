package com.example.moneymatterconnector.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.moneymatterconnector.R
import com.example.moneymatterconnector.ui.components.FormColumn
import com.example.moneymatterconnector.ui.components.MutedText
import com.example.moneymatterconnector.ui.components.PasswordField
import com.example.moneymatterconnector.ui.components.ResultText
import com.example.moneymatterconnector.ui.components.SaveAction
import com.example.moneymatterconnector.ui.components.SubPageScaffold

/** MoneyMatter server address and login. Save keeps the values; Test connection saves them and signs in. */
@Composable
fun ServerSettingsScreen(vm: ServerSettingsViewModel = hiltViewModel(), onBack: () -> Unit) {
    val state by vm.uiState.collectAsStateWithLifecycle()
    ServerSettingsContent(
        state = state,
        onServerUrlChange = vm::onServerUrlChange,
        onEmailChange = vm::onEmailChange,
        onPasswordChange = vm::onPasswordChange,
        onToggleShowPassword = vm::onToggleShowPassword,
        onSave = vm::save,
        onTestConnection = vm::testConnection,
        onBack = onBack,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ServerSettingsContent(
    state: ServerSettingsUiState,
    onServerUrlChange: (String) -> Unit,
    onEmailChange: (String) -> Unit,
    onPasswordChange: (String) -> Unit,
    onToggleShowPassword: () -> Unit,
    onSave: () -> Unit,
    onTestConnection: () -> Unit,
    onBack: () -> Unit,
) {
    SubPageScaffold(
        title = stringResource(R.string.settings_server),
        onBack = onBack,
        actions = {
            SaveAction(onClick = onSave)
        },
    ) { padding ->
        FormColumn(padding) {
            MutedText(stringResource(R.string.settings_server_hint))
            OutlinedTextField(
                value = state.serverUrl,
                onValueChange = onServerUrlChange,
                label = { Text(stringResource(R.string.settings_server_url)) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = state.email,
                onValueChange = onEmailChange,
                label = { Text(stringResource(R.string.settings_email)) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                modifier = Modifier.fillMaxWidth(),
            )
            PasswordField(
                value = state.password,
                onValueChange = onPasswordChange,
                label = stringResource(R.string.settings_password),
                visible = state.showPassword,
                onToggleVisible = onToggleShowPassword,
                modifier = Modifier.fillMaxWidth(),
            )

            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Button(enabled = !state.testing, onClick = onTestConnection) {
                    if (state.testing) {
                        CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp, color = MaterialTheme.colorScheme.onPrimary)
                        Spacer(Modifier.size(8.dp))
                    }
                    Text(stringResource(if (state.testing) R.string.settings_testing else R.string.settings_test_connection))
                }
                if (state.saved && !state.testing && state.result == null) {
                    MutedText(stringResource(R.string.settings_saved))
                }
            }

            state.result?.let { ResultText(it, ok = it.startsWith("Connected")) }
        }
    }
}
