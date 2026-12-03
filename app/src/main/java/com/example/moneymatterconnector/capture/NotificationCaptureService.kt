package com.example.moneymatterconnector.capture

import android.app.Notification
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import com.example.moneymatterconnector.MoneyMatterApp
import com.example.moneymatterconnector.data.CapturedNotification
import com.example.moneymatterconnector.work.ProcessNotificationWorker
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

    override fun onNotificationPosted(sbn: StatusBarNotification) {
        val extras = sbn.notification.extras
        val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty()
        val text = (extras.getCharSequence(Notification.EXTRA_BIG_TEXT)
            ?: extras.getCharSequence(Notification.EXTRA_TEXT))?.toString().orEmpty()
        if (title.isBlank() && text.isBlank()) return

        val container = (application as MoneyMatterApp).container
        val pkg = sbn.packageName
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
            ProcessNotificationWorker.enqueue(applicationContext, id)
        }
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }
}
