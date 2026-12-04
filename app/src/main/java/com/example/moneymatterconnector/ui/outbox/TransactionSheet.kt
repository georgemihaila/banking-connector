package com.example.moneymatterconnector.ui.outbox

import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.res.stringResource
import com.example.moneymatterconnector.R
import com.example.moneymatterconnector.data.OutboxItem
import com.example.moneymatterconnector.data.TransactionRecord
import com.example.moneymatterconnector.data.TxState
import com.example.moneymatterconnector.data.TxType
import com.example.moneymatterconnector.net.Account
import com.example.moneymatterconnector.ui.components.AmountText
import com.example.moneymatterconnector.ui.components.RecordField
import com.example.moneymatterconnector.ui.components.RecordSheet
import com.example.moneymatterconnector.ui.components.Tone
import com.example.moneymatterconnector.ui.components.categoryPath
import com.example.moneymatterconnector.ui.components.merchantLabel
import com.example.moneymatterconnector.ui.components.shortDateTime
import com.example.moneymatterconnector.ui.components.txStateLabel
import com.example.moneymatterconnector.ui.components.txTypeLabel

/**
 * The record sheet for one transaction, opened from the Sent and Queue tabs. It shows the transaction's fields,
 * the destination it went to, and the notification it was read from. [queued] is set while the transaction waits
 * to be sent, and then shows its attempts and last error. [pair] is the other leg of a transfer, if any.
 * [loadDetails] reads the notification and the destination's catalog once, when the sheet opens.
 */
@Composable
fun TransactionSheet(
    tx: TransactionRecord,
    pair: TransactionRecord?,
    queued: OutboxItem?,
    loadDetails: suspend (TransactionRecord) -> RecordDetails,
    onDismiss: () -> Unit,
) {
    val details by produceState(RecordDetails(), tx.id) { value = loadDetails(tx) }
    val accounts = details.catalog.accounts
    val none = stringResource(R.string.none)
    RecordSheet(
        sourceLabel = details.source?.appLabel ?: stringResource(R.string.outbox_record_title),
        statusLabel = txStateLabel(tx.state),
        statusTone = txStateTone(tx.state),
        onDismiss = onDismiss,
    ) {
        Text(merchantLabel(tx), style = MaterialTheme.typography.titleLarge)
        AmountText(tx, style = MaterialTheme.typography.titleLarge)
        HorizontalDivider()
        RecordField(stringResource(R.string.outbox_field_type), txTypeLabel(tx.type))
        RecordField(stringResource(R.string.outbox_field_currency), tx.currency)
        RecordField(
            stringResource(R.string.outbox_field_category),
            tx.categoryId?.let { categoryPath(details.catalog.categories, it).ifEmpty { it } }
                ?: stringResource(R.string.no_category),
        )
        RecordField(stringResource(R.string.outbox_field_account), accountName(accounts, tx.accountId) ?: none)
        tx.cardLast4?.let {
            RecordField(stringResource(R.string.outbox_field_card), stringResource(R.string.outbox_card_number, it))
        }
        RecordField(stringResource(R.string.outbox_field_date), shortDateTime(tx.occurredAt))
        pair?.let { leg ->
            // Income is the receiving side of a transfer, so its other leg is where the money came from.
            val other = accountName(accounts, leg.accountId) ?: none
            RecordField(
                stringResource(R.string.outbox_field_transfer),
                stringResource(
                    if (tx.type == TxType.INCOME) R.string.outbox_transfer_from else R.string.outbox_transfer_to,
                    other,
                ),
            )
        }
        RecordField(stringResource(R.string.outbox_field_sent_to), stringResource(tx.destination.labelRes))
        tx.remoteId?.let { RecordField(stringResource(R.string.outbox_field_reference), it) }
        tx.sentAt?.let { RecordField(stringResource(R.string.outbox_field_sent), shortDateTime(it)) }
        queued?.let { item ->
            Text(
                stringResource(R.string.outbox_attempts, item.attempts),
                style = MaterialTheme.typography.bodySmall,
            )
            item.lastError?.let {
                Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
            }
        }
        details.source?.let { n ->
            HorizontalDivider()
            Text(
                stringResource(R.string.outbox_original_notification),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (n.title.isNotBlank()) Text(n.title, style = MaterialTheme.typography.bodyLarge)
            Text(n.text, style = MaterialTheme.typography.bodyMedium)
        }
    }
}

/** The name of the account with [accountId], or the id itself when the catalog does not have it. Null for no account. */
fun accountName(accounts: List<Account>, accountId: String?): String? =
    accountId?.let { id -> accounts.firstOrNull { it.id == id }?.name ?: id }

/** The colour of a transaction's state pill: waiting is a warning, queued is in progress, sent is a success. */
private fun txStateTone(state: TxState): Tone = when (state) {
    TxState.PENDING_REVIEW -> Tone.WARNING
    TxState.QUEUED -> Tone.PRIMARY
    TxState.SENT -> Tone.SUCCESS
    TxState.REJECTED -> Tone.ERROR
}
