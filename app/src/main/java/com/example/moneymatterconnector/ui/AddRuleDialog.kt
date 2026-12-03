package com.example.moneymatterconnector.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.unit.dp
import com.example.moneymatterconnector.data.TxType
import com.example.moneymatterconnector.pipeline.RulePreview
import kotlinx.coroutines.launch

private val OkGreen = Color(0xFF2E7D32)

/**
 * Add-rule pop-up. You paste an example notification and can give optional hints (category, account,
 * instructions). Claude proposes a rule, which is shown for review. Nothing is saved or processed until
 * you press Save rule.
 */
@Composable
fun AddRuleDialog(vm: AppViewModel, onDismiss: () -> Unit) {
    val monitored by vm.apps.collectAsState(initial = emptyList())
    val enabledApps = monitored.filter { it.enabled }
    val accounts = vm.settings.accounts
    val categories = vm.settings.categories
    val scope = rememberCoroutineScope()

    var packageName by remember { mutableStateOf(enabledApps.firstOrNull()?.packageName.orEmpty()) }
    var title by remember { mutableStateOf("") }
    var example by remember { mutableStateOf("") }
    var categoryId by remember { mutableStateOf<String?>(null) }
    var accountId by remember { mutableStateOf<String?>(null) }
    var instructions by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var preview by remember { mutableStateOf<RulePreview?>(null) }
    var showCategoryPicker by remember { mutableStateOf(false) }
    var transferAccountId by remember { mutableStateOf<String?>(null) }
    val destinationOptions: List<Pair<String?, String>> = accounts.map { it.id to it.name }

    val appLabel = enabledApps.firstOrNull { it.packageName == packageName }?.label.orEmpty()
    val appOptions: List<Pair<String?, String>> = enabledApps.map { it.packageName to it.label }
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
        onDismissRequest = { if (!busy) onDismiss() },
        title = { Text(if (preview == null) "Add rule" else "Review rule") },
        text = {
            Column(
                Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                val p = preview
                when {
                    enabledApps.isEmpty() -> Text("Turn on an app in the Apps tab first.")
                    p == null -> {
                        PickerField("App", appLabel, appOptions) { packageName = it ?: packageName }
                        OutlinedTextField(
                            value = example,
                            onValueChange = { example = it },
                            label = { Text("Example notification text") },
                            minLines = 4,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        OutlinedTextField(
                            value = title,
                            onValueChange = { title = it },
                            label = { Text("Title (optional)") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Column(Modifier.fillMaxWidth()) {
                            Text("Category (optional)", style = MaterialTheme.typography.labelMedium)
                            OutlinedButton(onClick = { showCategoryPicker = true }, modifier = Modifier.fillMaxWidth()) {
                                Text(categoryId?.let { categoryPath(categories, it) } ?: "Let Claude decide")
                            }
                        }
                        PickerField(
                            "Account (optional)",
                            accountOptions.firstOrNull { it.first == accountId }?.second.orEmpty(),
                            accountOptions,
                        ) { accountId = it }
                        PickerField(
                            "Destination account (only for transfers)",
                            destinationOptions.firstOrNull { it.first == transferAccountId }?.second.orEmpty(),
                            destinationOptions,
                        ) { transferAccountId = it }
                        OutlinedTextField(
                            value = instructions,
                            onValueChange = { instructions = it },
                            label = { Text("Instructions for Claude (optional)") },
                            supportingText = { Text("For example: \"always income\" or \"ignore transfers to savings\"") },
                            minLines = 2,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Text(
                            "Nothing is saved or processed until you press Save rule.",
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                    else -> {
                        val categoryName = categories.firstOrNull { it.id == p.categoryId }?.name ?: "Not set"
                        val accountName = accounts.firstOrNull { it.id == p.accountId }?.name ?: "App's account (default)"
                        Text(p.summary, style = MaterialTheme.typography.bodyLarge)
                        Text("Category: $categoryName")
                        Text("Account: $accountName")
                        Text("Regex", style = MaterialTheme.typography.titleSmall)
                        Text(p.pattern ?: "None", style = MaterialTheme.typography.bodySmall, fontFamily = FontFamily.Monospace)
                        Text(
                            text = if (p.matchesExample) "Matches the example."
                            else p.error ?: "Does not match the example.",
                            color = if (p.matchesExample) OkGreen else MaterialTheme.colorScheme.error,
                        )
                    }
                }
            }
        },
        confirmButton = {
            val p = preview
            if (p == null) {
                Button(
                    enabled = enabledApps.isNotEmpty() && packageName.isNotBlank() && example.isNotBlank() && !busy,
                    onClick = {
                        busy = true
                        scope.launch {
                            preview = vm.suggestRule(
                                packageName, appLabel, title, example, categoryId, accountId, instructions,
                                transferAccountId,
                            )
                            busy = false
                        }
                    },
                ) { Text(if (busy) "Asking Claude…" else "Ask Claude") }
            } else {
                Button(
                    enabled = p.matchesExample && (p.type != TxType.TRANSFER || p.transferAccountId != null),
                    onClick = {
                        scope.launch {
                            vm.saveRule(p)
                            onDismiss()
                        }
                    },
                ) { Text("Save rule") }
            }
        },
        dismissButton = {
            TextButton(enabled = !busy, onClick = { if (preview == null) onDismiss() else preview = null }) {
                Text(if (preview == null) "Cancel" else "Back")
            }
        },
    )
}

@Composable
internal fun PickerField(
    label: String,
    value: String,
    options: List<Pair<String?, String>>,
    onSelect: (String?) -> Unit,
) {
    var open by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth()) {
        Text(label, style = MaterialTheme.typography.labelMedium)
        OutlinedButton(onClick = { open = true }, modifier = Modifier.fillMaxWidth()) {
            Text(value.ifBlank { "Choose" })
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            options.forEach { (id, text) ->
                DropdownMenuItem(
                    text = { Text(text) },
                    onClick = {
                        onSelect(id)
                        open = false
                    },
                )
            }
        }
    }
}
