package com.example.moneymatterconnector.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.example.moneymatterconnector.data.ParseRule
import com.example.moneymatterconnector.data.TxType
import com.example.moneymatterconnector.domain.RuleEngine

private val OkGreen = Color(0xFF2E7D32)

/**
 * Edits an existing rule: regex, type, category, account and trust. The test text box shows whether
 * the regex matches a sample notification and which amount it finds. Nothing is processed when saving.
 */
@Composable
fun EditRuleDialog(vm: AppViewModel, rule: ParseRule, appLabel: String, onDismiss: () -> Unit) {
    val categories = vm.settings.categories
    val accounts = vm.settings.accounts

    var pattern by remember { mutableStateOf(rule.pattern) }
    var type by remember { mutableStateOf(rule.type) }
    var categoryId by remember { mutableStateOf(rule.categoryId) }
    var accountId by remember { mutableStateOf(rule.accountId) }
    var transferAccountId by remember { mutableStateOf(rule.transferAccountId) }
    var trusted by remember { mutableStateOf(rule.trusted) }
    var sample by remember { mutableStateOf("") }
    var showCategoryPicker by remember { mutableStateOf(false) }

    val patternValid = RuleEngine.isValid(pattern)
    val needsAmount = type != TxType.IGNORE
    val hasAmountGroup = pattern.contains("(?<amount>")
    val canSave = pattern.isNotBlank() && patternValid && (!needsAmount || hasAmountGroup) &&
        (type != TxType.TRANSFER || transferAccountId != null)
    val destinationOptions: List<Pair<String?, String>> = accounts.map { it.id to it.name }

    val sampleMessage: Pair<String, Boolean>? = when {
        sample.isBlank() -> null
        !patternValid -> "The regular expression is not valid." to false
        else -> {
            val groups = RuleEngine.match(pattern, sample)
            when {
                groups == null -> "No match for this text." to false
                needsAmount && groups["amount"] == null -> "Matches, but no amount group was found." to false
                needsAmount -> "Matches. Amount found: ${groups["amount"]}" to true
                else -> "Matches. This text will be ignored." to true
            }
        }
    }

    val accountOptions: List<Pair<String?, String>> =
        listOf(null to "App's account (default)") + accounts.map { it.id to it.name }

    if (showCategoryPicker) {
        CategoryPickerDialog(
            categories = categories,
            selectedId = categoryId,
            onSelect = {
                categoryId = it
                showCategoryPicker = false
            },
            onDismiss = { showCategoryPicker = false },
        )
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Edit rule") },
        text = {
            Column(
                Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text("App: $appLabel", style = MaterialTheme.typography.titleSmall)

                OutlinedTextField(
                    value = pattern,
                    onValueChange = { pattern = it },
                    label = { Text("Regular expression") },
                    isError = !patternValid,
                    minLines = 2,
                    modifier = Modifier.fillMaxWidth(),
                )
                if (needsAmount && !hasAmountGroup) {
                    Text(
                        "Add a named group (?<amount>...) so the amount can be read.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }

                Text("Type", style = MaterialTheme.typography.labelMedium)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    TxType.entries.forEach { option ->
                        FilterChip(
                            selected = type == option,
                            onClick = { type = option },
                            label = { Text(option.name.lowercase()) },
                        )
                    }
                }

                Text("Category", style = MaterialTheme.typography.labelMedium)
                OutlinedButton(onClick = { showCategoryPicker = true }, modifier = Modifier.fillMaxWidth()) {
                    Text(categoryId?.let { categoryPath(categories, it) } ?: "No category")
                }

                PickerField(
                    "Account",
                    accountOptions.firstOrNull { it.first == accountId }?.second.orEmpty(),
                    accountOptions,
                ) { accountId = it }

                if (type == TxType.TRANSFER) {
                    PickerField(
                        "Destination account (required for transfers)",
                        destinationOptions.firstOrNull { it.first == transferAccountId }?.second.orEmpty(),
                        destinationOptions,
                    ) { transferAccountId = it }
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    Switch(checked = trusted, onCheckedChange = { trusted = it })
                    Spacer(Modifier.width(8.dp))
                    Text("Trusted: send matches without review")
                }

                OutlinedTextField(
                    value = sample,
                    onValueChange = { sample = it },
                    label = { Text("Test with a notification text (optional)") },
                    minLines = 2,
                    modifier = Modifier.fillMaxWidth(),
                )
                sampleMessage?.let { (message, ok) ->
                    Text(message, color = if (ok) OkGreen else MaterialTheme.colorScheme.error)
                }
            }
        },
        confirmButton = {
            Button(
                enabled = canSave,
                onClick = {
                    vm.updateRule(
                        rule.copy(
                            pattern = pattern,
                            type = type,
                            categoryId = categoryId,
                            accountId = accountId,
                            trusted = trusted,
                            transferAccountId = transferAccountId,
                        )
                    )
                    onDismiss()
                },
            ) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}
