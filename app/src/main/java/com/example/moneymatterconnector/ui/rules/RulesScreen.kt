package com.example.moneymatterconnector.ui.rules

import androidx.activity.compose.BackHandler
import com.example.moneymatterconnector.ui.components.CardListItem
import com.example.moneymatterconnector.ui.components.emptyStateItem
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Rule
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.moneymatterconnector.R
import com.example.moneymatterconnector.data.ParseRule
import com.example.moneymatterconnector.data.RuleSource
import com.example.moneymatterconnector.ui.components.AppIcon
import com.example.moneymatterconnector.ui.components.ConfirmDialog
import com.example.moneymatterconnector.ui.components.StatusPill
import com.example.moneymatterconnector.ui.components.Tone
import com.example.moneymatterconnector.ui.components.TopLevelScaffold
import com.example.moneymatterconnector.ui.components.listContentPadding
import com.example.moneymatterconnector.ui.components.txTypeLabel

/**
 * Parsing rules: regular expressions that read notifications. Tap a rule to edit it, use the switch to pause it,
 * and the menu to delete it. The button adds a new one. Long-press a rule to select several: then enable,
 * disable or delete the selected rules, or select them all.
 */
@OptIn(ExperimentalFoundationApi::class, ExperimentalMaterial3Api::class)
@Composable
fun RulesScreen(
    vm: RulesViewModel = hiltViewModel(),
    onNewRule: () -> Unit,
    onEditRule: (Long) -> Unit,
) {
    val state by vm.uiState.collectAsStateWithLifecycle()
    RulesContent(
        state = state,
        onNewRule = onNewRule,
        onEditRule = onEditRule,
        onToggle = vm::setEnabled,
        onDelete = vm::delete,
        onSetEnabledSelected = vm::setEnabledSelected,
        onDeleteSelected = vm::deleteSelected,
    )
}

/**
 * The stateless Rules list. Deletes ask for confirmation here before being reported through [onDelete] or
 * [onDeleteSelected]. Selection mode starts with a long press and ends with Cancel, Back, or after a bulk action.
 */
@OptIn(ExperimentalFoundationApi::class, ExperimentalMaterial3Api::class)
@Composable
fun RulesContent(
    state: RulesUiState,
    onNewRule: () -> Unit,
    onEditRule: (Long) -> Unit,
    onToggle: (ParseRule, Boolean) -> Unit,
    onDelete: (ParseRule) -> Unit,
    onSetEnabledSelected: (Set<Long>, Boolean) -> Unit,
    onDeleteSelected: (Set<Long>) -> Unit,
) {
    val rules = state.rules
    val labels = state.appLabels
    val listState = rememberLazyListState()
    // The extended button shrinks to an icon once the list has scrolled.
    val expandButton by remember { derivedStateOf { listState.firstVisibleItemIndex == 0 } }
    var pendingDelete by remember { mutableStateOf<ParseRule?>(null) }
    var confirmDeleteSelected by remember { mutableStateOf(false) }
    // The ids picked for a bulk action. Null when the list is not in selection mode.
    var selection by remember { mutableStateOf<Set<Long>?>(null) }

    val ruleIds: Set<Long> = rules.mapTo(HashSet()) { it.id }
    // Only rules still in the list count, in case one was deleted while selected.
    val selected: Set<Long> = selection?.intersect(ruleIds) ?: emptySet()
    val selecting = selection != null
    BackHandler(enabled = selecting) { selection = null }

    pendingDelete?.let { rule ->
        ConfirmDialog(
            title = stringResource(R.string.rules_delete_title),
            text = stringResource(R.string.rules_delete_body),
            confirmLabel = stringResource(R.string.action_delete),
            destructive = true,
            onConfirm = {
                onDelete(rule)
                pendingDelete = null
            },
            onDismiss = { pendingDelete = null },
        )
    }

    if (confirmDeleteSelected) {
        val count = selected.size
        ConfirmDialog(
            title = pluralStringResource(R.plurals.rules_delete_many_title, count, count),
            text = stringResource(R.string.rules_delete_many_body),
            confirmLabel = stringResource(R.string.action_delete),
            destructive = true,
            onConfirm = {
                onDeleteSelected(selected)
                confirmDeleteSelected = false
                selection = null
            },
            onDismiss = { confirmDeleteSelected = false },
        )
    }

    TopLevelScaffold(
        title = if (selecting) {
            pluralStringResource(R.plurals.rules_selected, selected.size, selected.size)
        } else {
            stringResource(R.string.tab_rules)
        },
        actions = {
            if (selecting) {
                val allSelected = rules.isNotEmpty() && selected.size == rules.size
                TextButton(onClick = { selection = if (allSelected) emptySet() else ruleIds }) {
                    Text(stringResource(if (allSelected) R.string.action_select_none else R.string.action_select_all))
                }
            }
        },
        floatingActionButton = {
            if (!selecting) {
                ExtendedFloatingActionButton(
                    onClick = onNewRule,
                    expanded = expandButton,
                    icon = { Icon(Icons.Filled.Add, contentDescription = null) },
                    text = { Text(stringResource(R.string.rules_new)) },
                )
            }
        },
        bottomBar = {
            if (selecting) {
                SelectionBar(
                    count = selected.size,
                    onCancel = { selection = null },
                    onEnable = {
                        onSetEnabledSelected(selected, true)
                        selection = null
                    },
                    onDisable = {
                        onSetEnabledSelected(selected, false)
                        selection = null
                    },
                    onDelete = { confirmDeleteSelected = true },
                )
            }
        },
    ) { padding ->
        LazyColumn(
            state = listState,
            contentPadding = listContentPadding(padding, extraBottom = 88.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            item {
                Text(
                    stringResource(R.string.rules_intro),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            emptyStateItem(show = rules.isEmpty(), icon = Icons.AutoMirrored.Filled.Rule, title = R.string.rules_empty_title, body = R.string.rules_empty_body)
            items(rules, key = { it.id }) { rule ->
                RuleRow(
                    rule = rule,
                    appLabel = labels[rule.packageName] ?: rule.packageName,
                    selecting = selecting,
                    checked = rule.id in selected,
                    onToggle = { onToggle(rule, it) },
                    onOpen = { onEditRule(rule.id) },
                    onLongPress = { selection = setOf(rule.id) },
                    onSelect = {
                        selection = if (rule.id in selected) selected - rule.id else selected + rule.id
                    },
                    onDelete = { pendingDelete = rule },
                    modifier = Modifier.animateItem(),
                )
            }
        }
    }
}

/** The bar that replaces the add button while rules are selected. The bulk actions apply to the selected rules. */
@Composable
private fun SelectionBar(
    count: Int,
    onCancel: () -> Unit,
    onEnable: () -> Unit,
    onDisable: () -> Unit,
    onDelete: () -> Unit,
) {
    Surface(tonalElevation = 3.dp) {
        Row(
            Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 8.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            TextButton(onClick = onCancel) { Text(stringResource(R.string.action_cancel)) }
            TextButton(onClick = onEnable, enabled = count > 0) { Text(stringResource(R.string.action_enable)) }
            TextButton(onClick = onDisable, enabled = count > 0) { Text(stringResource(R.string.action_disable)) }
            TextButton(onClick = onDelete, enabled = count > 0) {
                Text(stringResource(R.string.action_delete), color = MaterialTheme.colorScheme.error)
            }
        }
    }
}

@Composable
private fun RuleRow(
    rule: ParseRule,
    appLabel: String,
    selecting: Boolean,
    checked: Boolean,
    onToggle: (Boolean) -> Unit,
    onOpen: () -> Unit,
    onLongPress: () -> Unit,
    onSelect: () -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var menuOpen by remember { mutableStateOf(false) }
    CardListItem(
        modifier = modifier,
        // While selecting, a tap picks the rule instead of opening it, and a long press does nothing more.
        onClick = if (selecting) onSelect else onOpen,
        onLongClick = if (selecting) null else onLongPress,
        leading = {
            if (selecting) {
                Checkbox(checked = checked, onCheckedChange = null)
            } else {
                AppIcon(rule.packageName)
            }
        },
        headline = {
            Text(
                "$appLabel · ${txTypeLabel(rule.type)}",
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.titleSmall,
            )
        },
        supporting = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    rule.pattern,
                    style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    StatusPill(
                        label = stringResource(if (rule.trusted) R.string.rule_trusted else R.string.rule_needs_approval),
                        tone = if (rule.trusted) Tone.SUCCESS else Tone.WARNING,
                    )
                    StatusPill(
                        label = stringResource(
                            if (rule.source == RuleSource.AI) R.string.rule_source_claude else R.string.rule_source_you,
                        ),
                    )
                    Text(
                        stringResource(R.string.rule_matched, rule.hitCount),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        },
        trailing = {
            if (!selecting) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Switch(checked = rule.enabled, onCheckedChange = onToggle)
                    Box {
                        IconButton(onClick = { menuOpen = true }) {
                            Icon(Icons.Filled.MoreVert, contentDescription = stringResource(R.string.action_more))
                        }
                        DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.action_delete)) },
                                leadingIcon = { Icon(Icons.Filled.Delete, contentDescription = null) },
                                onClick = {
                                    menuOpen = false
                                    onDelete()
                                },
                            )
                        }
                    }
                }
            }
        },
    )
}
