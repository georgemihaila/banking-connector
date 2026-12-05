package com.example.bankingconnector.backup

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.DocumentsContract
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.hilt.work.HiltWorker
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ListenableWorker
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.example.bankingconnector.MainActivity
import com.example.bankingconnector.R
import com.example.bankingconnector.data.Settings
import com.example.bankingconnector.net.HttpStatusException
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.IOException
import java.time.Duration
import java.time.LocalDateTime
import java.time.LocalTime
import java.util.concurrent.TimeUnit
import javax.inject.Inject

/** The rules of the daily backup that do not touch Android: when it runs and which Drive copies it keeps. */
object DailyBackupPolicy {
    /** The unique work name, so there is only ever one daily job. */
    const val WORK_NAME = "daily-backup"

    /** Daily backups run at about this time, when the phone is most likely idle. */
    val RUN_AT: LocalTime = LocalTime.of(3, 0)

    /** How many daily copies stay in Drive. Older daily copies are deleted; copies made by hand are never touched. */
    const val KEEP_DRIVE_COPIES = 7

    /** Time from [now] until the next run at [RUN_AT]. A run exactly at [RUN_AT] waits for the next day. */
    fun delayUntilNextRun(now: LocalDateTime): Duration {
        val today = now.toLocalDate().atTime(RUN_AT)
        val next = if (now.isBefore(today)) today else now.toLocalDate().plusDays(1).atTime(RUN_AT)
        return Duration.between(now, next)
    }

    /**
     * The daily copies in Drive that fall outside the newest [keep]. The file names carry the time they were made,
     * so newest means the largest name. Files that were not made by the daily job are left out.
     */
    fun driveCopiesToDelete(files: List<DriveBackup>, keep: Int = KEEP_DRIVE_COPIES): List<DriveBackup> =
        files.filter { BackupFormat.isAutoFileName(it.name) }
            .sortedByDescending { it.name }
            .drop(keep)
}

/**
 * Makes the daily backup once a day, to a folder on the phone and/or to Google Drive, encrypted with the saved daily
 * password. Runs in the background, so a Drive copy only goes ahead when the access granted earlier still works.
 * Otherwise the job reports that the user has to open the app and allow it again.
 */
@HiltWorker
class DailyBackupWorker @AssistedInject constructor(
    @Assisted context: Context,
    @Assisted params: WorkerParameters,
    private val backups: BackupManager,
    private val settings: Settings,
    private val driveAuth: DriveAuth,
    private val drive: DriveBackupApi,
) : CoroutineWorker(context, params) {
    private val appContext = context.applicationContext

    override suspend fun doWork(): ListenableWorker.Result {
        val toFile = settings.dailyBackupFile
        val toDrive = settings.dailyBackupDrive
        if (!toFile && !toDrive) return ListenableWorker.Result.success()

        val password = settings.dailyBackupPassword
        if (password.length < BackupFormat.MIN_PASSWORD) {
            return finish(listOf(appContext.getString(R.string.backup_daily_error_no_password)))
        }

        val name = BackupFormat.autoFileName(LocalDateTime.now())
        val problems = mutableListOf<String>()
        try {
            val bytes = backups.export(settings.dailyBackupIncludeHistory, password)
            if (toFile) saveToFolder(bytes, name)?.let(problems::add)
            if (toDrive) uploadToDrive(bytes, name)?.let(problems::add)
        } catch (e: CancellationException) {
            throw e
        } catch (e: HttpStatusException) {
            // Google or Drive refused the call. HttpStatusException is an IOException, so it is caught first.
            problems += e.message ?: appContext.getString(R.string.backup_daily_error_io)
        } catch (e: IOException) {
            // Usually the network. Retry a few times before giving up for the day.
            if (runAttemptCount < MAX_ATTEMPTS) {
                settings.dailyBackupLastRun = System.currentTimeMillis()
                settings.dailyBackupLastError = appContext.getString(R.string.backup_daily_error_retry)
                return ListenableWorker.Result.retry()
            }
            problems += appContext.getString(R.string.backup_daily_error_io)
        } catch (e: Exception) {
            problems += appContext.getString(R.string.backup_daily_error_generic, e.message ?: e.javaClass.simpleName)
        }
        return finish(problems)
    }

    /** Records the outcome for the backup screen and tells the user when something went wrong. */
    private fun finish(problems: List<String>): ListenableWorker.Result {
        settings.dailyBackupLastRun = System.currentTimeMillis()
        settings.dailyBackupLastError = problems.joinToString(" ")
        if (problems.isNotEmpty()) notifyFailure(problems.joinToString(" "))
        return ListenableWorker.Result.success()
    }

    /**
     * Writes the file into the chosen folder, through the storage framework. Returns the problem, or null when it
     * worked. A folder the app can no longer write to makes the framework throw, which is reported as access lost.
     */
    private suspend fun saveToFolder(bytes: ByteArray, name: String): String? = withContext(Dispatchers.IO) {
        val folder = settings.dailyBackupFolder.takeIf { it.isNotBlank() }
            ?: return@withContext appContext.getString(R.string.backup_daily_error_no_folder)
        val tree = Uri.parse(folder)
        val parent = DocumentsContract.buildDocumentUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree))
        val file = try {
            DocumentsContract.createDocument(appContext.contentResolver, parent, "application/json", name)
        } catch (e: SecurityException) {
            return@withContext appContext.getString(R.string.backup_daily_error_folder_access)
        } catch (e: IllegalArgumentException) {
            return@withContext appContext.getString(R.string.backup_daily_error_folder_access)
        } ?: return@withContext appContext.getString(R.string.backup_daily_error_file_write)
        appContext.contentResolver.openOutputStream(file, "wt")?.use { it.write(bytes) }
            ?: return@withContext appContext.getString(R.string.backup_daily_error_file_write)
        null
    }

    /** Uploads the copy and deletes the daily copies beyond the newest [DailyBackupPolicy.KEEP_DRIVE_COPIES]. */
    private suspend fun uploadToDrive(bytes: ByteArray, name: String): String? {
        if (!driveAuth.configured) return appContext.getString(R.string.backup_daily_error_drive_not_configured)
        val token = when (val outcome = driveAuth.authorize()) {
            is DriveAuth.Outcome.Token -> outcome.value
            is DriveAuth.Outcome.NeedsConsent -> return appContext.getString(R.string.backup_daily_error_consent)
        }
        withContext(Dispatchers.IO) {
            drive.upload(token, name, bytes)
            DailyBackupPolicy.driveCopiesToDelete(drive.list(token)).forEach { drive.delete(token, it.id) }
        }
        return null
    }

    private fun notifyFailure(text: String) {
        val granted = ContextCompat.checkSelfPermission(appContext, Manifest.permission.POST_NOTIFICATIONS) ==
            PackageManager.PERMISSION_GRANTED
        if (!granted) return
        appContext.getSystemService(NotificationManager::class.java)
            .createNotificationChannel(NotificationChannel(CHANNEL_ID, "Backups", NotificationManager.IMPORTANCE_DEFAULT))
        val open = PendingIntent.getActivity(
            appContext,
            0,
            Intent(appContext, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val notification = NotificationCompat.Builder(appContext, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(appContext.getString(R.string.backup_daily_notify_title))
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setAutoCancel(true)
            .setContentIntent(open)
            .build()
        NotificationManagerCompat.from(appContext).notify(CHANNEL_ID, NOTIFICATION_ID, notification)
    }

    companion object {
        const val CHANNEL_ID = "backups"
        private const val NOTIFICATION_ID = 1
        private const val MAX_ATTEMPTS = 3
    }
}

/** Schedules or cancels the daily job from the saved settings. */
object DailyBackups {
    /**
     * Keeps exactly one daily job when a daily backup is on and a password is saved, and none otherwise. The first run
     * is at the next [DailyBackupPolicy.RUN_AT]. Drive copies wait for a network connection.
     */
    fun apply(context: Context, settings: Settings, now: LocalDateTime = LocalDateTime.now()) {
        val workManager = WorkManager.getInstance(context)
        val wanted = (settings.dailyBackupFile || settings.dailyBackupDrive) &&
            settings.dailyBackupPassword.length >= BackupFormat.MIN_PASSWORD
        if (!wanted) {
            workManager.cancelUniqueWork(DailyBackupPolicy.WORK_NAME)
            return
        }
        val network = if (settings.dailyBackupDrive) NetworkType.CONNECTED else NetworkType.NOT_REQUIRED
        val request = PeriodicWorkRequestBuilder<DailyBackupWorker>(1, TimeUnit.DAYS)
            .setInitialDelay(DailyBackupPolicy.delayUntilNextRun(now).toMillis(), TimeUnit.MILLISECONDS)
            .setConstraints(Constraints.Builder().setRequiredNetworkType(network).build())
            .build()
        workManager.enqueueUniquePeriodicWork(DailyBackupPolicy.WORK_NAME, ExistingPeriodicWorkPolicy.UPDATE, request)
    }
}
