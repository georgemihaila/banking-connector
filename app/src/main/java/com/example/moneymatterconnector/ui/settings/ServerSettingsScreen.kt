package com.example.moneymatterconnector.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Error
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import com.example.moneymatterconnector.R
import com.example.moneymatterconnector.data.Settings
import com.example.moneymatterconnector.ui.AppViewModel
import com.example.moneymatterconnector.ui.components.SubPageScaffold
import com.example.moneymatterconnector.ui.theme.extendedColors
import kotlinx.coroutines.launch

/** MoneyMatter server address and login. Save keeps the values; Test connection saves them and signs in. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ServerSettingsScreen(vm: AppViewModel = hiltViewModel(), onBack: () -> Unit) {
    val s = vm.settings
    val scope = rememberCoroutineScope()
    var serverUrl by remember { mutableStateOf(s.serverUrl) }
    var email by remember { mutableStateOf(s.email) }
    var password by remember { mutableStateOf(s.password) }
    var showPassword by remember { mutableStateOf(false) }
    var testing by remember { mutableStateOf(false) }
    var result by remember { mutableStateOf<String?>(null) }
    var saved by remember { mutableStateOf(false) }

    SubPageScaffold(
        title = stringResource(R.string.settings_server),
        onBack = onBack,
        actions = {
            TextButton(onClick = {
                saveServer(s, serverUrl, email, password)
                saved = true
            }) { Text(stringResource(R.string.action_save)) }
        },
    ) { padding ->
        Column(
            Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                stringResource(R.string.settings_server_hint),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            OutlinedTextField(
                value = serverUrl,
                onValueChange = {
                    serverUrl = it
                    saved = false
                },
                label = { Text(stringResource(R.string.settings_server_url)) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = email,
                onValueChange = {
                    email = it
                    saved = false
                },
                label = { Text(stringResource(R.string.settings_email)) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = password,
                onValueChange = {
                    password = it
                    saved = false
                },
                label = { Text(stringResource(R.string.settings_password)) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                visualTransformation = if (showPassword) VisualTransformation.None else PasswordVisualTransformation(),
                trailingIcon = { PasswordToggle(showPassword) { showPassword = !showPassword } },
                modifier = Modifier.fillMaxWidth(),
            )

            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Button(
                    enabled = !testing,
                    onClick = {
                        saveServer(s, serverUrl, email, password)
                        saved = true
                        testing = true
                        result = null
                        scope.launch {
                            result = vm.testConnection()
                            testing = false
                        }
                    },
                ) {
                    if (testing) {
                        CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp, color = MaterialTheme.colorScheme.onPrimary)
                        Spacer(Modifier.size(8.dp))
                    }
                    Text(stringResource(if (testing) R.string.settings_testing else R.string.settings_test_connection))
                }
                if (saved && !testing && result == null) {
                    Text(
                        stringResource(R.string.settings_saved),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            result?.let { message ->
                val ok = message.startsWith("Connected")
                Surface(
                    color = if (ok) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.errorContainer,
                    shape = MaterialTheme.shapes.medium,
                ) {
                    Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            if (ok) Icons.Filled.CheckCircle else Icons.Filled.Error,
                            contentDescription = null,
                            tint = if (ok) extendedColors.success else MaterialTheme.colorScheme.error,
                        )
                        Spacer(Modifier.size(12.dp))
                        Text(
                            message,
                            style = MaterialTheme.typography.bodyMedium,
                            color = if (ok) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onErrorContainer,
                        )
                    }
                }
            }
        }
    }
}

/** Stores the server details. Changing the server also forgets its "Auto-imported" tag, which is looked up again. */
internal fun saveServer(s: Settings, url: String, email: String, password: String) {
    s.serverUrl = url
    s.email = email
    s.password = password
    s.autoImportTagId = null // the tag belongs to a server; look it up again on the next send
}

/** Eye icon that shows or hides a password field. */
@Composable
internal fun PasswordToggle(visible: Boolean, onToggle: () -> Unit) {
    IconButton(onClick = onToggle) {
        Icon(
            if (visible) Icons.Filled.VisibilityOff else Icons.Filled.Visibility,
            contentDescription = stringResource(if (visible) R.string.action_hide else R.string.action_show),
        )
    }
}
