package com.example.moneymatterconnector.backup

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Process

/**
 * Starts the app again from its launcher activity, then ends this process. Used after a restore, so every
 * in-memory copy of the old data (the services, the workers, the open screens) is dropped. The launch is scheduled
 * through AlarmManager first, because the process ends right after.
 */
fun restartApp(context: Context) {
    val launch = context.packageManager.getLaunchIntentForPackage(context.packageName) ?: return
    launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
    val pending = PendingIntent.getActivity(
        context,
        0,
        launch,
        PendingIntent.FLAG_CANCEL_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )
    context.getSystemService(AlarmManager::class.java).set(AlarmManager.RTC, System.currentTimeMillis() + RESTART_DELAY_MS, pending)
    Process.killProcess(Process.myPid())
}

private const val RESTART_DELAY_MS = 300L
