package com.example.bankingconnector.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.example.bankingconnector.R
import com.example.bankingconnector.data.CapturedNotification
import com.example.bankingconnector.data.NotifStatus
import com.example.bankingconnector.data.TransactionRecord
import com.example.bankingconnector.data.TxState

/**
 * The detail sheet for one captured notification, from Home or the Outbox. [tx] is the transaction it produced, if any.
 * [onRetry] runs the notification through the processor again; null when it cannot be retried.
 * [onIgnore] marks it ignored, which removes its "Needs attention" status; null when it cannot be ignored.
 * [onApproveIgnore] and [onRejectIgnore] decide the ignore rule Claude proposed for it; null when there is none to decide.
 */
@Composable
fun NotificationSheet(
    n: CapturedNotification,
    tx: TransactionRecord?,
    categoryName: String?,
    onChangeCategory: () -> Unit,
    onRetry: (() -> Unit)?,
    onIgnore: (() -> Unit)? = null,
    onApproveIgnore: (() -> Unit)? = null,
    onRejectIgnore: (() -> Unit)? = null,
    retrying: Boolean,
    onDismiss: () -> Unit,
) {
    val created = tx != null && n.status == NotifStatus.TRANSACTION
    RecordSheet(
        sourceLabel = n.appLabel,
        statusLabel = notifStatusLabel(n.status),
        statusTone = notifStatusTone(n.status),
        onDismiss = onDismiss,
    ) {
        Text(n.title.ifBlank { stringResource(R.string.notif_no_title) }, style = MaterialTheme.typography.titleLarge)
        Text(n.text, style = MaterialTheme.typography.bodyLarge)
        n.note?.let {
            Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Text(
            shortDateTime(n.postedAt),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        if (onRetry != null) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Button(onClick = onRetry, enabled = !retrying) { Text(stringResource(R.string.notif_retry)) }
                if (onIgnore != null) {
                    OutlinedButton(onClick = onIgnore, enabled = !retrying) { Text(stringResource(R.string.notif_ignore)) }
                }
                if (retrying) CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp)
            }
        }

        if (onApproveIgnore != null && onRejectIgnore != null) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Button(onClick = onApproveIgnore) { Text(stringResource(R.string.notif_approve_ignore)) }
                OutlinedButton(onClick = onRejectIgnore) { Text(stringResource(R.string.notif_reject_ignore)) }
            }
        }

        if (tx != null && created) {
            HorizontalDivider()
            Row(verticalAlignment = Alignment.CenterVertically) {
                AmountText(
                    tx = tx,
                    modifier = Modifier.weight(1f),
                    style = MaterialTheme.typography.titleLarge,
                )
                StatusPill(label = txStateLabel(tx.state))
            }
            Text(
                stringResource(R.string.notif_category, categoryName ?: stringResource(R.string.none)),
                style = MaterialTheme.typography.bodyMedium,
            )
            if (tx.state == TxState.SENT) {
                Text(
                    stringResource(R.string.notif_sent_change_in_app),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                Button(onClick = onChangeCategory) { Text(stringResource(R.string.action_change_category)) }
            }
        }
    }
}
