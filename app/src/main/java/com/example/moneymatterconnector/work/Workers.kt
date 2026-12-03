package com.example.moneymatterconnector.work

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.example.moneymatterconnector.MoneyMatterApp
import java.io.IOException
import java.util.concurrent.TimeUnit

/** Classifies one captured notification. Retries when the network is down (Claude call failed). */
class ProcessNotificationWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): androidx.work.ListenableWorker.Result {
        val id = inputData.getLong(KEY_ID, -1L)
        if (id < 0) return androidx.work.ListenableWorker.Result.failure()
        val container = (applicationContext as MoneyMatterApp).container
        return try {
            container.processor.process(id)
            androidx.work.ListenableWorker.Result.success()
        } catch (e: IOException) {
            androidx.work.ListenableWorker.Result.retry()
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
class SendOutboxWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): androidx.work.ListenableWorker.Result {
        val container = (applicationContext as MoneyMatterApp).container
        container.sender.sendDue()
        // Failures already have their own backoff in the outbox, so this run always succeeds.
        return androidx.work.ListenableWorker.Result.success()
    }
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
