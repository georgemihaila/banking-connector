package com.example.moneymatterconnector.capture

import android.app.Notification
import android.content.ComponentName
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import com.example.moneymatterconnector.data.AppDatabase
import com.example.moneymatterconnector.data.CapturedNotification
import com.example.moneymatterconnector.data.Settings
import com.example.moneymatterconnector.destination.DestinationSettings
import com.example.moneymatterconnector.work.ProcessNotificationWorker
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * Stores notifications from the apps you enabled. The callback only saves the row and schedules
 * processing, so the system is never kept waiting.
 */
@AndroidEntryPoint
class NotificationCaptureService : NotificationListenerService() {
    @Inject lateinit var db: AppDatabase
    @Inject lateinit var settings: Settings
    @Inject lateinit var destinations: DestinationSettings

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val locator by lazy { LocationFinder(applicationContext) }

    override fun onNotificationPosted(sbn: StatusBarNotification) {
        val extras = sbn.notification.extras
        val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty()
        val text = (extras.getCharSequence(Notification.EXTRA_BIG_TEXT)
            ?: extras.getCharSequence(Notification.EXTRA_TEXT))?.toString().orEmpty()
        if (title.isBlank() && text.isBlank()) return

        val pkg = sbn.packageName
        scope.launch {
            val app = db.apps().get(pkg, destinations.activeDestination)
            if (app == null || !app.enabled) return@launch
            val id = db.notifications().insert(
                CapturedNotification(
                    packageName = pkg,
                    appLabel = app.label,
                    title = title,
                    text = text,
                    postedAt = sbn.postTime,
                )
            )
            // Only captured notifications count as a capture. Ongoing notifications from other apps do not.
            settings.lastCapturedAt = System.currentTimeMillis()
            // Where the phone is now, so the transaction can be tagged with it later. Skipped when unavailable.
            locator.current()?.let { db.notifications().setLocation(id, it.latitude, it.longitude) }
            ProcessNotificationWorker.enqueue(applicationContext, id)
        }
    }

    override fun onListenerConnected() {
        super.onListenerConnected()
        settings.lastConnectedAt = System.currentTimeMillis()
        KeepAliveService.start(this)
    }

    /** Without this, a disconnect (memory pressure, system restart of the listener) stops capture until the app is reopened. */
    override fun onListenerDisconnected() {
        super.onListenerDisconnected()
        requestRebind(ComponentName(this, NotificationCaptureService::class.java))
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }
}
