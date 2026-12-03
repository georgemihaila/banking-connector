package com.example.moneymatterconnector.capture

import android.app.Notification
import android.content.ComponentName
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import com.example.moneymatterconnector.MoneyMatterApp
import com.example.moneymatterconnector.data.CapturedNotification
import com.example.moneymatterconnector.work.ProcessNotificationWorker
import com.example.moneymatterconnector.capture.KeepAliveService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/**
 * Stores notifications from the apps you enabled. The callback only saves the row and schedules
 * processing, so the system is never kept waiting.
 */
class NotificationCaptureService : NotificationListenerService() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val locator by lazy { LocationFinder(applicationContext) }

    override fun onNotificationPosted(sbn: StatusBarNotification) {
        val extras = sbn.notification.extras
        val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty()
        val text = (extras.getCharSequence(Notification.EXTRA_BIG_TEXT)
            ?: extras.getCharSequence(Notification.EXTRA_TEXT))?.toString().orEmpty()
        if (title.isBlank() && text.isBlank()) return

        val container = (application as MoneyMatterApp).container
        val pkg = sbn.packageName
        container.settings.lastCapturedAt = System.currentTimeMillis()
        scope.launch {
            val app = container.db.apps().get(pkg)
            if (app == null || !app.enabled) return@launch
            val id = container.db.notifications().insert(
                CapturedNotification(
                    packageName = pkg,
                    appLabel = app.label,
                    title = title,
                    text = text,
                    postedAt = sbn.postTime,
                )
            )
            // Where the phone is now, so the transaction can be tagged with it later. Skipped when unavailable.
            locator.current()?.let { container.db.notifications().setLocation(id, it.latitude, it.longitude) }
            ProcessNotificationWorker.enqueue(applicationContext, id)
        }
    }

    override fun onListenerConnected() {
        super.onListenerConnected()
        val container = (application as MoneyMatterApp).container
        container.settings.lastConnectedAt = System.currentTimeMillis()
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
