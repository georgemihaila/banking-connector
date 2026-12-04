package com.example.moneymatterconnector.pipeline

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.example.moneymatterconnector.R
import com.example.moneymatterconnector.data.AppDatabase
import com.example.moneymatterconnector.MainActivity
import com.example.moneymatterconnector.data.TransactionRecord
import com.example.moneymatterconnector.destination.DestinationText
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Tells the user, through a system notification, what happened to a notification in the background.
 * Each captured notification and each send has its own slot (tag and id), so a retry or a later result
 * replaces the earlier message instead of piling up next to it.
 *
 * Tapping a message opens the matching place in the app. A message that waits for review also offers
 * Approve and Reject, which [OutcomeActionReceiver] carries out.
 */
@Singleton
class OutcomeNotifier @Inject constructor(
    private val db: AppDatabase,
    @param:ApplicationContext private val context: Context,
    private val text: DestinationText,
) : SendFailureNotices {

    override fun showSendFailed(tx: TransactionRecord, destinationName: String, reason: String) = show(
        TAG_SEND,
        tx.id,
        Outcomes.sendFailed(tx, text.format(R.string.outcome_not_sent_title, destinationName), reason),
        openNotificationId = tx.notificationId,
    )

    override fun clearSendFailed(txId: Long) = cancel(TAG_SEND, txId)

    /** Reports the stored result of a captured notification, once it has been processed. */
    suspend fun reportProcessed(notificationId: Long) {
        val n = db.notifications().get(notificationId)
        val tx = n?.transactionId?.let { db.transactions().get(it) }
        show(TAG_PROCESSED, notificationId, Outcomes.forNotification(n, tx))
    }

    /**
     * Shows [outcome] in the slot identified by [tag] and [id]. A tap opens [openNotificationId] in the app.
     * Does nothing if the user has not allowed notifications.
     */
    fun show(tag: String, id: Long, outcome: Outcome, openNotificationId: Long? = id) {
        val granted = ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
            PackageManager.PERMISSION_GRANTED
        if (!granted) return

        context.getSystemService(NotificationManager::class.java)
            .createNotificationChannel(NotificationChannel(CHANNEL_ID, "Transaction results", NotificationManager.IMPORTANCE_DEFAULT))

        val open = openIntent(tag, id, openNotificationId)
        val builder = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_home)
            .setContentTitle(outcome.title)
            .setContentText(outcome.text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(outcome.text))
            // Ignored and duplicate notifications are expected, so they stay quiet.
            .setSilent(outcome.kind == OutcomeKind.SKIPPED)
            // Updating the slot (for example after an approval) must not alert again.
            .setOnlyAlertOnce(true)
            .setAutoCancel(true)
            .setContentIntent(open)

        outcome.approvalId?.let { txId ->
            builder.addAction(0, "Approve", actionIntent(OutcomeActionReceiver.ACTION_APPROVE, txId, id))
            builder.addAction(0, "Reject", actionIntent(OutcomeActionReceiver.ACTION_REJECT, txId, id))
            builder.addAction(0, "View", open)
        }
        NotificationManagerCompat.from(context).notify(tag, id.toInt(), builder.build())
    }

    /** Removes a message shown in the slot [tag] and [id], for example once a send has succeeded. */
    fun cancel(tag: String, id: Long) {
        NotificationManagerCompat.from(context).cancel(tag, id.toInt())
    }

    private fun openIntent(tag: String, id: Long, openNotificationId: Long?): PendingIntent {
        val intent = Intent(context, MainActivity::class.java).apply {
            openNotificationId?.let { putExtra(EXTRA_NOTIFICATION_ID, it) }
        }
        return PendingIntent.getActivity(context, requestCode(tag, id, "open"), intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    }

    private fun actionIntent(action: String, txId: Long, slotId: Long): PendingIntent {
        val intent = Intent(context, OutcomeActionReceiver::class.java)
            .setAction(action)
            .putExtra(OutcomeActionReceiver.EXTRA_TRANSACTION_ID, txId)
            .putExtra(OutcomeActionReceiver.EXTRA_SLOT_ID, slotId)
        return PendingIntent.getBroadcast(context, requestCode(action, slotId, txId.toString()), intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    }

    /** Distinct per message, so each PendingIntent keeps its own extras. */
    private fun requestCode(vararg parts: Any): Int = parts.joinToString("/").hashCode()

    companion object {
        const val TAG_PROCESSED = "processed"
        const val TAG_SEND = "send"

        /** Extra on the tap intent: the captured notification to open. */
        const val EXTRA_NOTIFICATION_ID = "open_notification_id"
        private const val CHANNEL_ID = "results"
    }
}
