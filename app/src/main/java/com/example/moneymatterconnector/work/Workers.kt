package com.example.moneymatterconnector.work

import android.content.Context
import androidx.hilt.work.HiltWorker
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.ListenableWorker
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.example.moneymatterconnector.pipeline.NotificationProcessor
import com.example.moneymatterconnector.pipeline.OutboxSender
import com.example.moneymatterconnector.pipeline.OutcomeNotifier
import com.example.moneymatterconnector.pipeline.Outcomes
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import java.io.IOException
import java.util.concurrent.TimeUnit
import javax.inject.Inject

/**
 * Classifies one captured notification and tells the user the outcome. Retries when the network is down
 * (Claude call failed); the "will retry" message is replaced by the final outcome.
 */
@HiltWorker
class ProcessNotificationWorker @AssistedInject constructor(
    @Assisted context: Context,
    @Assisted params: WorkerParameters,
    private val processor: NotificationProcessor,
    private val notifier: OutcomeNotifier,
) : CoroutineWorker(context, params) {
    override suspend fun doWork(): ListenableWorker.Result {
        val id = inputData.getLong(KEY_ID, -1L)
        if (id < 0) return ListenableWorker.Result.failure()
        return try {
            processor.process(id)
            notifier.reportProcessed(id)
            ListenableWorker.Result.success()
        } catch (e: IOException) {
            notifier.show(
                OutcomeNotifier.TAG_PROCESSED,
                id,
                Outcomes.failed("Network problem, will retry."),
            )
            ListenableWorker.Result.retry()
        } catch (e: CancellationException) {
            // WorkManager stopped the work. Not a failure to report.
            throw e
        } catch (e: Exception) {
            notifier.show(
                OutcomeNotifier.TAG_PROCESSED,
                id,
                Outcomes.failed("Unexpected error: ${e.message?.take(160) ?: e.javaClass.simpleName}"),
            )
            ListenableWorker.Result.failure()
        }
    }

    companion object {
        private const val KEY_ID = "notification_id"

        fun enqueue(context: Context, notificationId: Long) {
            val request = OneTimeWorkRequestBuilder<ProcessNotificationWorker>()
                .setInputData(workDataOf(KEY_ID to notificationId))
                .build()
            WorkManager.getInstance(context).enqueue(request)
        }
    }
}

/** Sends the outbox. Runs on demand and every 15 minutes, only when there is a network connection. */
@HiltWorker
class SendOutboxWorker @AssistedInject constructor(
    @Assisted context: Context,
    @Assisted params: WorkerParameters,
    private val sender: OutboxSender,
) : CoroutineWorker(context, params) {
    override suspend fun doWork(): ListenableWorker.Result {
        sender.sendDue()
        // Failures already have their own backoff in the outbox, so this run always succeeds.
        return ListenableWorker.Result.success()
    }
}

/** Asks for the send queue to run. An interface, so the repositories can be tested without WorkManager. */
fun interface SendScheduler {
    fun requestSend()
}

class WorkManagerSendScheduler @Inject constructor(
    @param:ApplicationContext private val context: Context,
) : SendScheduler {
    override fun requestSend() = SendWork.enqueue(context)
}

object SendWork {
    private val networkConstraint = Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()

    fun enqueue(context: Context) {
        val request = OneTimeWorkRequestBuilder<SendOutboxWorker>()
            .setConstraints(networkConstraint)
            .build()
        WorkManager.getInstance(context).enqueueUniqueWork(ONE_OFF, ExistingWorkPolicy.KEEP, request)
    }

    fun schedulePeriodic(context: Context) {
        val request = PeriodicWorkRequestBuilder<SendOutboxWorker>(15, TimeUnit.MINUTES)
            .setConstraints(networkConstraint)
            .build()
        WorkManager.getInstance(context)
            .enqueueUniquePeriodicWork(PERIODIC, ExistingPeriodicWorkPolicy.KEEP, request)
    }

    private const val ONE_OFF = "send-outbox"
    private const val PERIODIC = "send-outbox-periodic"
}
