package com.example.moneymatterconnector.ui.rules

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Rule
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.moneymatterconnector.R
import com.example.moneymatterconnector.data.ParseRule
import com.example.moneymatterconnector.data.TxType
import com.example.moneymatterconnector.domain.RuleEngine
import com.example.moneymatterconnector.pipeline.RulePreview
import com.example.moneymatterconnector.pipeline.RuleRequest
import com.example.moneymatterconnector.ui.components.CategoryPickerSheet
import com.example.moneymatterconnector.ui.components.EmptyState
import com.example.moneymatterconnector.ui.components.PickerField
import com.example.moneymatterconnector.ui.components.SubPageScaffold
import com.example.moneymatterconnector.ui.components.categoryPath
import com.example.moneymatterconnector.ui.components.txTypeLabel
import com.example.moneymatterconnector.ui.theme.extendedColors

/**
 * Full-screen rule page. With no rule id it is the add flow: describe an example notification, ask Claude,
 * then review the regex it proposes before saving. With a rule id it edits that rule.
 */
@Composable
fun RuleEditorScreen(vm: RuleEditorViewModel = hiltViewModel(), onBack: () -> Unit) {
    val state by vm.uiState.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) { vm.saved.collect { onBack() } }

    when (val s = state) {
        RuleEditorUiState.Loading -> MissingRule(onBack) { CircularProgressIndicator() }
        RuleEditorUiState.NotFound -> MissingRule(onBack) {
            EmptyState(
                icon = Icons.AutoMirrored.Filled.Rule,
                title = stringResource(R.string.rule_not_found),
            )
        }
        is RuleEditorUiState.Editing -> EditRuleScreen(state = s, onSave = vm::updateRule, onBack = onBack)
        is RuleEditorUiState.Adding -> AddRuleScreen(
            state = s,
            onSuggest = vm::suggest,
            onClearPreview = vm::clearPreview,
            onSave = vm::saveProposal,
            onBack = onBack,
        )
    }
}

/** A page for a rule that is still loading or no longer exists. */
@Composable
private fun MissingRule(onBack: () -> Unit, content: @Composable () -> Unit) {
    SubPageScaffold(title = stringResource(R.string.rule_edit_title), onBack = onBack) { padding ->
        Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) { content() }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun EditRuleScreen(state: RuleEditorUiState.Editing, onSave: (ParseRule) -> Unit, onBack: () -> Unit) {
    val rule = state.rule
    val categories = state.categories
    val accounts = state.accounts

    var pattern by remember(rule.id) { mutableStateOf(rule.pattern) }
    var type by remember(rule.id) { mutableStateOf(rule.type) }
    var categoryId by remember(rule.id) { mutableStateOf(rule.categoryId) }
    var accountId by remember(rule.id) { mutableStateOf(rule.accountId) }
    var transferAccountId by remember(rule.id) { mutableStateOf(rule.transferAccountId) }
    var trusted by remember(rule.id) { mutableStateOf(rule.trusted) }
    var sample by remember(rule.id) { mutableStateOf("") }
    var showCategory by remember { mutableStateOf(false) }

    val patternValid = RuleEngine.isValid(pattern)
    val needsAmount = type != TxType.IGNORE
    val canSave = canSaveRule(pattern, type, transferAccountId)
    val sampleMessage = checkSample(pattern, type, sample)?.describe()

    val accountOptions: List<Pair<String?, String>> =
        listOf(null to stringResource(R.string.rule_account_default)) + accounts.map { it.id to it.name }
    val destinationOptions: List<Pair<String?, String>> = accounts.map { it.id to it.name }

    if (showCategory) {
        CategoryPickerSheet(
            categories = categories,
            selectedId = categoryId,
            onSelect = {
                categoryId = it
                showCategory = false
            },
            onDismiss = { showCategory = false },
        )
    }

    SubPageScaffold(
        title = stringResource(R.string.rule_edit_title),
        onBack = onBack,
        actions = {
            TextButton(
                enabled = canSave,
                onClick = {
                    onSave(
                        rule.copy(
                            pattern = pattern,
                            type = type,
                            categoryId = categoryId,
                            accountId = accountId,
                            trusted = trusted,
                            transferAccountId = transferAccountId,
                        ),
                    )
                },
            ) { Text(stringResource(R.string.action_save)) }
        },
    ) { padding ->
        Column(
            Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Text(
                stringResource(R.string.rule_app_label, state.appLabel),
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.primary,
            )

            OutlinedTextField(
                value = pattern,
                onValueChange = { pattern = it },
                label = { Text(stringResource(R.string.rule_regex)) },
                isError = !patternValid,
                minLines = 2,
                textStyle = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace),
                modifier = Modifier.fillMaxWidth(),
            )
            if (needsAmount && !hasAmountGroup(pattern)) {
                Text(
                    stringResource(R.string.rule_add_amount_group),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
            }

            Text(stringResource(R.string.rule_type), style = MaterialTheme.typography.labelLarge)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TxType.entries.forEach { option ->
                    FilterChip(
                        selected = type == option,
                        onClick = { type = option },
                        label = { Text(txTypeLabel(option)) },
                    )
                }
            }

            Text(stringResource(R.string.rule_category), style = MaterialTheme.typography.labelLarge)
            OutlinedButton(onClick = { showCategory = true }, modifier = Modifier.fillMaxWidth()) {
                Text(categoryId?.let { categoryPath(categories, it) } ?: stringResource(R.string.rule_no_category))
            }

            PickerField(
                label = stringResource(R.string.rule_account),
                value = accountOptions.firstOrNull { it.first == accountId }?.second.orEmpty(),
                options = accountOptions,
                onSelect = { accountId = it },
            )

            if (type == TxType.TRANSFER) {
                PickerField(
                    label = stringResource(R.string.rule_destination_required),
                    value = destinationOptions.firstOrNull { it.first == transferAccountId }?.second.orEmpty(),
                    options = destinationOptions,
                    onSelect = { transferAccountId = it },
                )
            }

            ListItem(
                headlineContent = { Text(stringResource(R.string.rule_trusted)) },
                supportingContent = { Text(stringResource(R.string.rule_trusted_hint)) },
                trailingContent = { Switch(checked = trusted, onCheckedChange = { trusted = it }) },
            )

            OutlinedTextField(
                value = sample,
                onValueChange = { sample = it },
                label = { Text(stringResource(R.string.rule_test_optional)) },
                minLines = 2,
                modifier = Modifier.fillMaxWidth(),
            )
            sampleMessage?.let { (message, ok) ->
                Text(
                    message,
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (ok) extendedColors.success else MaterialTheme.colorScheme.error,
                )
            }
        }
    }
}

/** The message for a sample check, and whether it counts as a success. */
@Composable
private fun SampleCheck.describe(): Pair<String, Boolean> = when (this) {
    SampleCheck.InvalidPattern -> stringResource(R.string.rule_invalid_regex) to false
    SampleCheck.NoMatch -> stringResource(R.string.rule_no_match) to false
    SampleCheck.NoAmount -> stringResource(R.string.rule_no_amount) to false
    is SampleCheck.AmountFound -> stringResource(R.string.rule_amount_found, amount) to true
    SampleCheck.MatchesIgnored -> stringResource(R.string.rule_matches_ignored) to true
}

/** Add flow, step 1 (describe an example) and step 2 (review the regex Claude proposed). */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AddRuleScreen(
    state: RuleEditorUiState.Adding,
    onSuggest: (RuleRequest) -> Unit,
    onClearPreview: () -> Unit,
    onSave: (RulePreview) -> Unit,
    onBack: () -> Unit,
) {
    val enabledApps = state.apps
    val accounts = state.accounts
    val categories = state.categories

    var packageName by remember { mutableStateOf("") }
    var title by remember { mutableStateOf("") }
    var example by remember { mutableStateOf("") }
    var categoryId by remember { mutableStateOf<String?>(null) }
    var accountId by remember { mutableStateOf<String?>(null) }
    var transferAccountId by remember { mutableStateOf<String?>(null) }
    var instructions by remember { mutableStateOf("") }
    var showCategory by remember { mutableStateOf(false) }

    // Preselect the first enabled app once the list has loaded.
    LaunchedEffect(enabledApps) {
        if (packageName.isBlank()) packageName = enabledApps.firstOrNull()?.packageName.orEmpty()
    }

    val appLabel = enabledApps.firstOrNull { it.packageName == packageName }?.label.orEmpty()
    val appOptions: List<Pair<String?, String>> = enabledApps.map { it.packageName to it.label }
    val accountOptions: List<Pair<String?, String>> =
        listOf(null to stringResource(R.string.rule_account_default)) + accounts.map { it.id to it.name }
    val destinationOptions: List<Pair<String?, String>> = accounts.map { it.id to it.name }
    val p = state.preview

    // Back from the review goes to the form, not out of the page.
    BackHandler(enabled = p != null) { onClearPreview() }

    if (showCategory) {
        CategoryPickerSheet(
            categories = categories,
            selectedId = categoryId,
            onSelect = {
                categoryId = it
                showCategory = false
            },
            onDismiss = { showCategory = false },
        )
    }

    SubPageScaffold(
        title = stringResource(if (p == null) R.string.rule_new_title else R.string.rule_review_title),
        onBack = { if (p != null) onClearPreview() else onBack() },
        bottomBar = {
            Surface(tonalElevation = 3.dp) {
                Row(
                    Modifier.fillMaxWidth().padding(16.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (p == null) {
                        Button(
                            modifier = Modifier.fillMaxWidth(),
                            enabled = enabledApps.isNotEmpty() && packageName.isNotBlank() && example.isNotBlank() && !state.busy,
                            onClick = {
                                onSuggest(
                                    RuleRequest(
                                        packageName, appLabel, title, example, categoryId, accountId, instructions,
                                        transferAccountId,
                                    ),
                                )
                            },
                        ) { Text(stringResource(if (state.busy) R.string.rule_asking_claude else R.string.rule_ask_claude)) }
                    } else {
                        TextButton(enabled = !state.busy, onClick = onClearPreview) { Text(stringResource(R.string.action_back)) }
                        Spacer(Modifier.weight(1f))
                        Button(
                            enabled = p.matchesExample && (p.type != TxType.TRANSFER || p.transferAccountId != null),
                            onClick = { onSave(p) },
                        ) { Text(stringResource(R.string.action_save_rule)) }
                    }
                }
            }
        },
    ) { padding ->
        Column(
            Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            if (p == null) {
                if (enabledApps.isEmpty()) {
                    Text(stringResource(R.string.rule_need_app), style = MaterialTheme.typography.bodyLarge)
                } else {
                    PickerField(
                        label = stringResource(R.string.rule_app),
                        value = appLabel,
                        options = appOptions,
                        onSelect = { packageName = it ?: packageName },
                    )
                    OutlinedTextField(
                        value = example,
                        onValueChange = { example = it },
                        label = { Text(stringResource(R.string.rule_example)) },
                        minLines = 4,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = title,
                        onValueChange = { title = it },
                        label = { Text(stringResource(R.string.rule_title_optional)) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Text(stringResource(R.string.rule_category_optional), style = MaterialTheme.typography.labelLarge)
                    OutlinedButton(onClick = { showCategory = true }, modifier = Modifier.fillMaxWidth()) {
                        Text(categoryId?.let { categoryPath(categories, it) } ?: stringResource(R.string.rule_claude_decides))
                    }
                    PickerField(
                        label = stringResource(R.string.rule_account_optional),
                        value = accountOptions.firstOrNull { it.first == accountId }?.second.orEmpty(),
                        options = accountOptions,
                        onSelect = { accountId = it },
                    )
                    PickerField(
                        label = stringResource(R.string.rule_destination_transfers),
                        value = destinationOptions.firstOrNull { it.first == transferAccountId }?.second.orEmpty(),
                        options = destinationOptions,
                        onSelect = { transferAccountId = it },
                    )
                    OutlinedTextField(
                        value = instructions,
                        onValueChange = { instructions = it },
                        label = { Text(stringResource(R.string.rule_instructions)) },
                        supportingText = { Text(stringResource(R.string.rule_instructions_hint)) },
                        minLines = 2,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Text(
                        stringResource(R.string.rule_nothing_saved),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            } else {
                val categoryName = categories.firstOrNull { it.id == p.categoryId }?.name
                    ?: stringResource(R.string.rule_no_category)
                val accountName = accounts.firstOrNull { it.id == p.accountId }?.name
                    ?: stringResource(R.string.rule_account_default)
                Text(p.summary, style = MaterialTheme.typography.bodyLarge)
                Text(stringResource(R.string.rule_summary_category, categoryName), style = MaterialTheme.typography.bodyMedium)
                Text(stringResource(R.string.rule_summary_account, accountName), style = MaterialTheme.typography.bodyMedium)
                Text(stringResource(R.string.rule_regex_title), style = MaterialTheme.typography.titleSmall)
                Text(
                    p.pattern ?: stringResource(R.string.rule_none),
                    style = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace),
                )
                Text(
                    text = if (p.matchesExample) stringResource(R.string.rule_matches_example)
                    else p.error ?: stringResource(R.string.rule_not_match),
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (p.matchesExample) extendedColors.success else MaterialTheme.colorScheme.error,
                )
            }
        }
    }
}
