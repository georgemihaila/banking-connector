package com.example.moneymatterconnector.ui.rules

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Rule
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.draw.clip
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
import com.example.moneymatterconnector.ui.components.EmptyState
import com.example.moneymatterconnector.ui.components.StatusPill
import com.example.moneymatterconnector.ui.components.Tone
import com.example.moneymatterconnector.ui.components.TopLevelScaffold
import com.example.moneymatterconnector.ui.components.listContentPadding
import com.example.moneymatterconnector.ui.components.rowColors
import com.example.moneymatterconnector.ui.components.txTypeLabel

/**
 * Parsing rules: regular expressions that read notifications. Tap a rule to edit it, use the switch to pause it,
 * and the menu to delete it. The button adds a new one.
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
    )
}

/** The stateless Rules list. Delete asks for confirmation here before reporting it through [onDelete]. */
@OptIn(ExperimentalFoundationApi::class, ExperimentalMaterial3Api::class)
@Composable
fun RulesContent(
    state: RulesUiState,
    onNewRule: () -> Unit,
    onEditRule: (Long) -> Unit,
    onToggle: (ParseRule, Boolean) -> Unit,
    onDelete: (ParseRule) -> Unit,
) {
    val rules = state.rules
    val labels = state.appLabels
    val listState = rememberLazyListState()
    // The extended button shrinks to an icon once the list has scrolled.
    val expandButton by remember { derivedStateOf { listState.firstVisibleItemIndex == 0 } }
    var pendingDelete by remember { mutableStateOf<ParseRule?>(null) }

    pendingDelete?.let { rule ->
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
            title = { Text(stringResource(R.string.rules_delete_title)) },
            text = { Text(stringResource(R.string.rules_delete_body)) },
            confirmButton = {
                TextButton(onClick = {
                    onDelete(rule)
                    pendingDelete = null
                }) { Text(stringResource(R.string.action_delete), color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { pendingDelete = null }) { Text(stringResource(R.string.action_cancel)) } },
        )
    }

    TopLevelScaffold(
        title = stringResource(R.string.tab_rules),
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = onNewRule,
                expanded = expandButton,
                icon = { Icon(Icons.Filled.Add, contentDescription = null) },
                text = { Text(stringResource(R.string.rules_new)) },
            )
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
            if (rules.isEmpty()) {
                item {
                    EmptyState(
                        icon = Icons.AutoMirrored.Filled.Rule,
                        title = stringResource(R.string.rules_empty_title),
                        body = stringResource(R.string.rules_empty_body),
                    )
                }
            }
            items(rules, key = { it.id }) { rule ->
                RuleRow(
                    rule = rule,
                    appLabel = labels[rule.packageName] ?: rule.packageName,
                    onToggle = { onToggle(rule, it) },
                    onOpen = { onEditRule(rule.id) },
                    onDelete = { pendingDelete = rule },
                    modifier = Modifier.animateItem(),
                )
            }
        }
    }
}

@Composable
private fun RuleRow(
    rule: ParseRule,
    appLabel: String,
    onToggle: (Boolean) -> Unit,
    onOpen: () -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var menuOpen by remember { mutableStateOf(false) }
    ListItem(
        modifier = modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.medium)
            .clickable(onClick = onOpen),
        colors = rowColors(),
        leadingContent = { AppIcon(rule.packageName) },
        headlineContent = {
            Text(
                "$appLabel · ${txTypeLabel(rule.type)}",
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.titleSmall,
            )
        },
        supportingContent = {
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
        trailingContent = {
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
        },
    )
}
