package com.example.moneymatterconnector.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.material3.OutlinedButton
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.example.moneymatterconnector.R
import com.example.moneymatterconnector.net.Category

private class CategoryNode(val category: Category) {
    val children = mutableListOf<CategoryNode>()
}

/** Builds the parent/child tree. Categories whose parent is unknown are shown at the top level. */
private fun buildTree(categories: List<Category>): List<CategoryNode> {
    val nodes = categories.associate { it.id to CategoryNode(it) }
    val roots = mutableListOf<CategoryNode>()
    for (node in nodes.values) {
        val parent = node.category.parentId?.let { nodes[it] }
        if (parent != null && parent !== node) parent.children.add(node) else roots.add(node)
    }
    fun sortRecursively(list: MutableList<CategoryNode>) {
        list.sortBy { it.category.name.lowercase() }
        list.forEach { sortRecursively(it.children) }
    }
    sortRecursively(roots)
    return roots
}

/** "Groceries › Supermarket" style path, used as the label when searching. */
fun categoryPath(categories: List<Category>, id: String): String {
    val byId = categories.associateBy { it.id }
    val names = mutableListOf<String>()
    var current: Category? = byId[id]
    var guard = 0
    while (current != null && guard++ < 20) {
        names.add(0, current.name)
        current = current.parentId?.let { byId[it] }
    }
    return names.joinToString(" › ")
}

/**
 * Bottom sheet for choosing a category. Shows the categories as a tree you can expand, or a flat
 * list of matching paths when you type in the search box.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CategoryPickerSheet(
    categories: List<Category>,
    selectedId: String?,
    onSelect: (String?) -> Unit,
    onDismiss: () -> Unit,
) {
    var query by remember { mutableStateOf("") }
    var expanded by remember { mutableStateOf(categories.map { it.id }.toSet()) }
    val roots = remember(categories) { buildTree(categories) }
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        Column(Modifier.padding(horizontal = 16.dp).padding(bottom = 16.dp)) {
            Text(
                stringResource(R.string.category_title),
                style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.padding(bottom = 12.dp),
            )
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                label = { Text(stringResource(R.string.search)) },
                leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(8.dp))
            LazyColumn(Modifier.fillMaxWidth().heightIn(max = 480.dp)) {
                item {
                    CategoryRow(
                        name = stringResource(R.string.category_let_claude_decide),
                        depth = 0,
                        selected = selectedId == null,
                        expandable = false,
                        expanded = false,
                        onToggle = {},
                        onClick = { onSelect(null) },
                    )
                }
                if (query.isBlank()) {
                    val visible = mutableListOf<Pair<CategoryNode, Int>>()
                    flatten(roots, expanded, 0, visible)
                    items(visible, key = { it.first.category.id }) { (node, depth) ->
                        val id = node.category.id
                        CategoryRow(
                            name = node.category.name,
                            depth = depth,
                            selected = selectedId == id,
                            expandable = node.children.isNotEmpty(),
                            expanded = id in expanded,
                            onToggle = { expanded = if (id in expanded) expanded - id else expanded + id },
                            onClick = { onSelect(id) },
                        )
                    }
                } else {
                    val matches = categories
                        .map { it to categoryPath(categories, it.id) }
                        .filter { (_, path) -> path.contains(query, ignoreCase = true) }
                        .sortedBy { it.second.lowercase() }
                    items(matches, key = { it.first.id }) { (category, path) ->
                        CategoryRow(
                            name = path,
                            depth = 0,
                            selected = selectedId == category.id,
                            expandable = false,
                            expanded = false,
                            onToggle = {},
                            onClick = { onSelect(category.id) },
                        )
                    }
                }
            }
        }
    }
}

private fun flatten(
    nodes: List<CategoryNode>,
    expanded: Set<String>,
    depth: Int,
    out: MutableList<Pair<CategoryNode, Int>>,
) {
    for (node in nodes) {
        out.add(node to depth)
        if (node.category.id in expanded) flatten(node.children, expanded, depth + 1, out)
    }
}

@Composable
private fun CategoryRow(
    name: String,
    depth: Int,
    selected: Boolean,
    expandable: Boolean,
    expanded: Boolean,
    onToggle: () -> Unit,
    onClick: () -> Unit,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(start = (depth * 20).dp, top = 2.dp, bottom = 2.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (expandable) {
            IconButton(onClick = onToggle) {
                Icon(
                    imageVector = if (expanded) Icons.Filled.ExpandMore else Icons.Filled.ChevronRight,
                    contentDescription = stringResource(if (expanded) R.string.action_collapse else R.string.action_expand),
                )
            }
        } else {
            Spacer(Modifier.width(48.dp))
        }
        Text(
            text = name,
            modifier = Modifier.weight(1f),
            style = if (depth == 0) MaterialTheme.typography.titleSmall else MaterialTheme.typography.bodyMedium,
            color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
        )
        if (selected) {
            Icon(Icons.Filled.Check, contentDescription = stringResource(R.string.category_selected), tint = MaterialTheme.colorScheme.primary)
        }
    }
}

/** The path of a category for display, or [emptyText] when there is none. */
fun categoryLabel(categories: List<Category>, categoryId: String?, emptyText: String): String =
    categoryId?.let { categoryPath(categories, it) } ?: emptyText

/** A labelled button that shows the chosen category and opens the category picker when tapped. */
@Composable
fun CategoryField(
    label: String,
    categories: List<Category>,
    categoryId: String?,
    emptyText: String,
    onClick: () -> Unit,
) {
    // The gap between the label and the button matches the form's spacing.
    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Text(label, style = MaterialTheme.typography.labelLarge)
        OutlinedButton(onClick = onClick, modifier = Modifier.fillMaxWidth()) {
            Text(categoryLabel(categories, categoryId, emptyText))
        }
    }
}
