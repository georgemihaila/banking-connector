package com.example.bankingconnector.pipeline

import com.example.bankingconnector.data.CapturedNotification
import com.example.bankingconnector.data.NotifStatus
import com.example.bankingconnector.data.TransactionRecord
import com.example.bankingconnector.data.TxState
import com.example.bankingconnector.data.TxType
import com.example.bankingconnector.ui.components.formatMoney

/** The four kinds of result the user is told about after a notification is handled in the background. */
enum class OutcomeKind { CREATED, PENDING_APPROVAL, SKIPPED, FAILED }

/**
 * One message for the user: what happened, and the words to show. [approvalId] is set when the transaction
 * waits for review, so the message can offer Approve and Reject.
 */
data class Outcome(
    val kind: OutcomeKind,
    val title: String,
    val text: String,
    val approvalId: Long? = null,
)

/** Turns stored results into the messages the user sees. Pure Kotlin, so it can be tested without Android. */
object Outcomes {

    /**
     * The outcome of a notification, from what is stored after processing it.
     * [transaction] is the transaction the notification produced, if any.
     */
    fun forNotification(notification: CapturedNotification?, transaction: TransactionRecord?): Outcome {
        if (notification == null) return failed("The notification could not be found.")
        val note = notification.note
        return when (notification.status) {
            NotifStatus.TRANSACTION -> when {
                transaction == null -> failed("The transaction was not saved.")
                transaction.state == TxState.PENDING_REVIEW -> Outcome(
                    OutcomeKind.PENDING_APPROVAL,
                    "Pending approval",
                    "${describe(transaction)}. Approve or reject it here or in the Outbox.",
                    approvalId = transaction.id,
                )
                transaction.state == TxState.REJECTED -> Outcome(
                    OutcomeKind.SKIPPED,
                    "Not recorded",
                    "${describe(transaction)} was rejected.",
                )
                // Queued or already sent to the destination.
                else -> Outcome(
                    OutcomeKind.CREATED,
                    "Transaction recorded",
                    listOfNotNull(describe(transaction), note).joinToString(". "),
                )
            }
            NotifStatus.DUPLICATE -> Outcome(OutcomeKind.SKIPPED, "Duplicate, not recorded", note.orEmpty())
            NotifStatus.IGNORED -> Outcome(OutcomeKind.SKIPPED, "Ignored", note.orEmpty())
            NotifStatus.UNCLASSIFIED -> failed(note ?: "It needs your attention in the Outbox.")
            NotifStatus.NEW -> failed("Processing did not finish.")
        }
    }

    /** A failure before any result was stored, such as an unexpected error. */
    fun failed(text: String): Outcome = Outcome(OutcomeKind.FAILED, "Could not record", text)

    /**
     * Whether a notification can be run through the processor again: only one that needs attention and produced no
     * transaction, so a retry cannot record the same payment twice.
     */
    fun canRetry(notification: CapturedNotification): Boolean =
        notification.status == NotifStatus.UNCLASSIFIED && notification.transactionId == null

    /**
     * The transaction is saved but could not be sent yet. [title] names the destination and is built from the
     * string resources by the caller. The transaction is retried in the background.
     */
    fun sendFailed(transaction: TransactionRecord, title: String, reason: String): Outcome = Outcome(
        OutcomeKind.FAILED,
        title,
        "${describe(transaction)}. $reason Will retry.",
    )

    /** A short line about a transaction, such as "Expense of RON 12.50 at Lidl". */
    fun describe(transaction: TransactionRecord): String {
        val amount = formatMoney(transaction.amountMinor, transaction.currency)
        if (transaction.pairId != null) return "Transfer of $amount"
        val verb = if (transaction.type == TxType.INCOME) "Income" else "Expense"
        return transaction.merchant?.let { "$verb of $amount at $it" } ?: "$verb of $amount"
    }
}
