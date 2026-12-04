package com.example.bankingconnector.ui.destinations

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.InputChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.bankingconnector.R
import com.example.bankingconnector.destination.ConfigField
import com.example.bankingconnector.destination.DestinationProvider
import com.example.bankingconnector.destination.FieldKind
import com.example.bankingconnector.destination.LocalList
import com.example.bankingconnector.ui.components.ConfirmDialog
import com.example.bankingconnector.ui.components.DestinationIcon
import com.example.bankingconnector.ui.components.FormColumn
import com.example.bankingconnector.ui.components.MutedText
import com.example.bankingconnector.ui.components.PasswordField
import com.example.bankingconnector.ui.components.PickerField
import com.example.bankingconnector.ui.components.ResultText
import com.example.bankingconnector.ui.components.SaveAction
import com.example.bankingconnector.ui.components.SubPageScaffold

/**
 * One destination's settings page. The form is drawn from the provider's fields. Save keeps the values;
 * Test connection saves them and connects; Remove credentials deletes them after a confirmation.
 */
@Composable
fun DestinationSettingsScreen(
    vm: DestinationSettingsViewModel = hiltViewModel(),
    onBack: () -> Unit,
    onSaved: (() -> Unit)? = null,
) {
    val state by vm.uiState.collectAsStateWithLifecycle()
    DestinationSettingsContent(
        state = state,
        provider = vm.provider,
        onValueChange = vm::onValueChange,
        onCustomValues = vm::onCustomValues,
        onToggleReveal = vm::toggleReveal,
        onAddItem = vm::addListItem,
        onRemoveItem = vm::removeListItem,
        onSave = {
            vm.save()
            onSaved?.invoke()
        },
        onTestConnection = vm::testConnection,
        onAskRemove = vm::askRemove,
        onCancelRemove = vm::cancelRemove,
        onConfirmRemove = vm::removeCredentials,
        onBack = onBack,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DestinationSettingsContent(
    state: DestinationFormState,
    provider: DestinationProvider?,
    onValueChange: (String, String) -> Unit,
    onCustomValues: (Map<String, String>) -> Unit,
    onToggleReveal: (String) -> Unit,
    onAddItem: (String, String) -> Unit,
    onRemoveItem: (String, String) -> Unit,
    onSave: () -> Unit,
    onTestConnection: () -> Unit,
    onAskRemove: () -> Unit,
    onCancelRemove: () -> Unit,
    onConfirmRemove: () -> Unit,
    onBack: () -> Unit,
) {
    SubPageScaffold(
        title = state.name,
        onBack = onBack,
        actions = {
            if (state.available) SaveAction(onClick = onSave)
        },
    ) { padding ->
        if (!state.available) {
            FormColumn(padding) {
                DestinationHeader(state)
                MutedText(stringResource(R.string.destination_unavailable))
            }
        } else {
            FormColumn(padding) {
                DestinationHeader(state)
                MutedText(stringResource(if (state.active) R.string.destination_is_active else R.string.destination_not_active))
                state.fields.forEach { field ->
                    FieldInput(
                        field = field,
                        state = state,
                        onValueChange = onValueChange,
                        onToggleReveal = onToggleReveal,
                        onAddItem = onAddItem,
                        onRemoveItem = onRemoveItem,
                    )
                }
                if (provider != null) {
                    provider.CustomSection(values = state.values, onValuesChange = onCustomValues)
                }

                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Button(enabled = !state.testing, onClick = onTestConnection) {
                        if (state.testing) {
                            CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp, color = MaterialTheme.colorScheme.onPrimary)
                            Spacer(Modifier.size(8.dp))
                        }
                        Text(stringResource(if (state.testing) R.string.settings_testing else R.string.settings_test_connection))
                    }
                    if (state.saved && !state.testing && state.message == null) {
                        MutedText(stringResource(R.string.settings_saved))
                    }
                }

                state.message?.let { ResultText(it.text, ok = it.ok) }

                if (state.configured) {
                    TextButton(onClick = onAskRemove) {
                        Text(stringResource(R.string.destination_remove), color = MaterialTheme.colorScheme.error)
                    }
                }
            }
        }
    }

    if (state.confirmRemove) {
        ConfirmDialog(
            title = stringResource(R.string.destination_remove_title),
            text = stringResource(R.string.destination_remove_body, state.name),
            confirmLabel = stringResource(R.string.destination_remove),
            onConfirm = onConfirmRemove,
            onDismiss = onCancelRemove,
            destructive = true,
        )
    }
}

/** The destination's icon and name at the top of its page. */
@Composable
private fun DestinationHeader(state: DestinationFormState) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        DestinationIcon(state.type, size = 56.dp)
        Text(state.name, style = MaterialTheme.typography.titleLarge)
    }
}

/** One field of the form, drawn by its kind. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun FieldInput(
    field: ConfigField,
    state: DestinationFormState,
    onValueChange: (String, String) -> Unit,
    onToggleReveal: (String) -> Unit,
    onAddItem: (String, String) -> Unit,
    onRemoveItem: (String, String) -> Unit,
) {
    val value = state.values[field.key].orEmpty()
    val label = stringResource(field.labelRes)
    val hint = field.hintRes?.let { stringResource(it) }
    val modifier = Modifier.fillMaxWidth()
    when (field.kind) {
        FieldKind.TEXT, FieldKind.URL, FieldKind.MULTILINE -> {
            val supporting: (@Composable () -> Unit)? = if (hint == null) null else ({ Text(hint) })
            OutlinedTextField(
                value = value,
                onValueChange = { onValueChange(field.key, it) },
                label = { Text(label) },
                supportingText = supporting,
                singleLine = field.kind != FieldKind.MULTILINE,
                minLines = if (field.kind == FieldKind.MULTILINE) 3 else 1,
                keyboardOptions = KeyboardOptions(
                    keyboardType = if (field.kind == FieldKind.URL) KeyboardType.Uri else KeyboardType.Text,
                ),
                modifier = modifier,
            )
        }
        FieldKind.SECRET -> {
            PasswordField(
                value = value,
                onValueChange = { onValueChange(field.key, it) },
                label = label,
                visible = field.key in state.revealed,
                onToggleVisible = { onToggleReveal(field.key) },
                modifier = modifier,
            )
            if (hint != null) MutedText(hint)
        }
        FieldKind.LOCAL_LIST -> {
            LocalListInput(
                label = label,
                items = LocalList.decode(value),
                onAdd = { onAddItem(field.key, it) },
                onRemove = { onRemoveItem(field.key, it) },
            )
            if (hint != null) MutedText(hint)
        }
        // Drawn by the provider's custom section, if it has one.
        FieldKind.HIDDEN -> Unit
        FieldKind.REMOTE_CHOICE -> {
            val choices = state.choices[field.key].orEmpty()
            PickerField(
                label = label,
                selectedId = value.ifBlank { null },
                options = choices.map { it.id to it.label },
                onSelect = { onValueChange(field.key, it.orEmpty()) },
                modifier = modifier,
            )
            if (choices.isEmpty()) MutedText(stringResource(R.string.destination_choices_hint))
            if (hint != null) MutedText(hint)
        }
    }
}

/** A list of names the user types, one chip each. Tapping a chip removes it. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun LocalListInput(
    label: String,
    items: List<String>,
    onAdd: (String) -> Unit,
    onRemove: (String) -> Unit,
) {
    var draft by remember { mutableStateOf("") }
    MutedText(label, style = MaterialTheme.typography.labelLarge)
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedTextField(
            value = draft,
            onValueChange = { draft = it },
            placeholder = { Text(label) },
            singleLine = true,
            modifier = Modifier.weight(1f),
        )
        TextButton(
            enabled = draft.isNotBlank(),
            onClick = {
                onAdd(draft)
                draft = ""
            },
        ) { Text(stringResource(R.string.action_add)) }
    }
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        items.forEach { item ->
            InputChip(
                selected = false,
                onClick = { onRemove(item) },
                label = { Text(item) },
                trailingIcon = {
                    Icon(Icons.Filled.Close, contentDescription = stringResource(R.string.destination_list_remove, item))
                },
            )
        }
    }
}
