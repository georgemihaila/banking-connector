package com.example.bankingconnector.ui.components

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.example.bankingconnector.R
import com.example.bankingconnector.data.TransactionRecord
import com.example.bankingconnector.data.TxState
import com.example.bankingconnector.data.repository.DeleteOutcome

/**
 * Asks what a delete removes: from this app only, or from the app and the destination too. [remoteNames] are the
 * destinations that can delete the chosen items there. Without any, the dialog has one choice, and [unsupportedNames]
 * says which destinations keep their copies.
 */
@Composable
fun DeleteDialog(
    count: Int,
    remoteNames: List<String>,
    unsupportedNames: List<String>,
    onLocal: () -> Unit,
    onRemote: () -> Unit,
    onDismiss: () -> Unit,
) {
    val canRemote = remoteNames.isNotEmpty()
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(pluralStringResource(R.plurals.delete_title_items, count, count)) },
        text = {
            Text(
                when {
                    canRemote -> stringResource(R.string.delete_body_remote, remoteNames.joinToString())
                    unsupportedNames.isNotEmpty() -> stringResource(R.string.delete_body_unsupported, unsupportedNames.joinToString())
                    else -> stringResource(R.string.delete_body_local)
                },
            )
        },
        confirmButton = {
            if (canRemote) {
                TextButton(onClick = onRemote) {
                    Text(
                        stringResource(R.string.delete_also_remote, remoteNames.joinToString()),
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            } else {
                TextButton(onClick = onLocal) {
                    Text(stringResource(R.string.delete_action), color = MaterialTheme.colorScheme.error)
                }
            }
        },
        dismissButton = {
            if (canRemote) {
                TextButton(onClick = onLocal) { Text(stringResource(R.string.delete_only_app)) }
            } else {
                TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) }
            }
        },
    )
}

/** The bar that replaces the bottom of the page while items are selected. Delete asks what to remove. */
@Composable
fun DeleteSelectionBar(count: Int, onCancel: () -> Unit, onDelete: () -> Unit) {
    Surface(tonalElevation = 3.dp) {
        Row(
            Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 8.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            TextButton(onClick = onCancel) { Text(stringResource(R.string.action_cancel)) }
            TextButton(onClick = onDelete, enabled = count > 0) {
                Icon(Icons.Filled.Delete, contentDescription = null, tint = MaterialTheme.colorScheme.error)
                Spacer(Modifier.width(8.dp))
                Text(stringResource(R.string.delete_action), color = MaterialTheme.colorScheme.error)
            }
        }
    }
}

/**
 * A row that a swipe to the right turns into a delete: a red strip with the delete button shows at its left. The row
 * springs back and [onDelete] asks what to delete, so a swipe alone removes nothing. While [enabled] is false the row
 * does not react to swipes, as when items are selected.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SwipeDeleteBox(
    enabled: Boolean,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier,
    /** The shape of the row, so the delete background matches a grouped row's corners. */
    shape: Shape = MaterialTheme.shapes.medium,
    content: @Composable () -> Unit,
) {
    val state = rememberSwipeToDismissBoxState(
        confirmValueChange = { value ->
            if (enabled && value == SwipeToDismissBoxValue.StartToEnd) onDelete()
            false
        },
    )
    SwipeToDismissBox(
        state = state,
        modifier = modifier,
        enableDismissFromEndToStart = false,
        backgroundContent = {
            if (enabled) {
                Box(
                    Modifier
                        .fillMaxSize()
                        .clip(shape)
                        .background(MaterialTheme.colorScheme.errorContainer)
                        .padding(start = 20.dp),
                    contentAlignment = Alignment.CenterStart,
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Filled.Delete, contentDescription = null, tint = MaterialTheme.colorScheme.onErrorContainer)
                        Spacer(Modifier.width(8.dp))
                        Text(stringResource(R.string.delete_action), color = MaterialTheme.colorScheme.onErrorContainer)
                    }
                }
            }
        },
    ) {
        content()
    }
}

/**
 * The destinations that can delete the sent ones among [txs], and the destinations that cannot. Only sent transactions
 * are in either list, since a transaction that was never sent exists only in the app.
 */
@Composable
fun deleteNames(txs: List<TransactionRecord>, canRemote: (TransactionRecord) -> Boolean): Pair<List<String>, List<String>> {
    val sent = txs.filter { it.state == TxState.SENT }
    val remote = sent.filter(canRemote).map { stringResource(it.destination.labelRes) }.distinct()
    val unsupported = sent.filterNot(canRemote).map { stringResource(it.destination.labelRes) }.distinct()
    return remote to unsupported
}

/** The line shown after a delete: how many went, or how many a destination refused to delete and were kept. */
fun deleteReport(context: Context, outcome: DeleteOutcome): String =
    if (outcome.failed > 0) {
        context.getString(R.string.delete_kept, outcome.failed)
    } else {
        context.getString(R.string.delete_done, outcome.deleted)
    }
