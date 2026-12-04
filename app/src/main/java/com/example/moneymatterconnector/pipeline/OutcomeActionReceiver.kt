package com.example.moneymatterconnector.pipeline

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.example.moneymatterconnector.R
import com.example.moneymatterconnector.data.AppDatabase
import com.example.moneymatterconnector.data.TxState
import com.example.moneymatterconnector.data.repository.TransactionRepository
import com.example.moneymatterconnector.destination.DestinationText
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * Carries out the Approve and Reject buttons on a "Pending approval" message, then replaces that message
 * with the result. Only transactions that still wait for review are changed; anything else just
 * clears the message.
 */
@AndroidEntryPoint
class OutcomeActionReceiver : BroadcastReceiver() {

    @Inject lateinit var db: AppDatabase
    @Inject lateinit var transactions: TransactionRepository
    @Inject lateinit var notifier: OutcomeNotifier
    @Inject lateinit var text: DestinationText

    override fun onReceive(context: Context, intent: Intent) {
        val approve = intent.action == ACTION_APPROVE
        if (!approve && intent.action != ACTION_REJECT) return
        val txId = intent.getLongExtra(EXTRA_TRANSACTION_ID, -1L)
        val slotId = intent.getLongExtra(EXTRA_SLOT_ID, -1L)
        if (txId < 0 || slotId < 0) return

        // The database work can outlive the receiver's callback, so it runs on a scope and the receiver is kept alive.
        val result = goAsync()
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                val tx = db.transactions().get(txId)
                if (tx == null || tx.state != TxState.PENDING_REVIEW) {
                    notifier.cancel(OutcomeNotifier.TAG_PROCESSED, slotId)
                    return@launch
                }
                val description = Outcomes.describe(tx)
                if (approve) {
                    transactions.approve(tx)
                    val queued = text.format(R.string.notif_queued_for, text.nameOf(tx.destination))
                    notifier.show(OutcomeNotifier.TAG_PROCESSED, slotId, Outcome(OutcomeKind.CREATED, "Approved", "$description. $queued."))
                } else {
                    transactions.reject(tx)
                    notifier.show(OutcomeNotifier.TAG_PROCESSED, slotId, Outcome(OutcomeKind.SKIPPED, "Rejected", "$description."))
                }
            } catch (e: Exception) {
                val verb = if (approve) "approve" else "reject"
                notifier.show(
                    OutcomeNotifier.TAG_PROCESSED,
                    slotId,
                    Outcome(OutcomeKind.FAILED, "Could not $verb", e.message?.take(160) ?: e.javaClass.simpleName),
                )
            } finally {
                result.finish()
            }
        }
    }

    companion object {
        const val ACTION_APPROVE = "com.example.moneymatterconnector.action.APPROVE"
        const val ACTION_REJECT = "com.example.moneymatterconnector.action.REJECT"
        const val EXTRA_TRANSACTION_ID = "transaction_id"
        const val EXTRA_SLOT_ID = "slot_id"
    }
}
