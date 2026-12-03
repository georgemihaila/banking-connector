package com.example.moneymatterconnector.pipeline

/** Runs one captured notification through the rules or Claude. Implemented by [NotificationProcessor]. */
interface NotificationHandler {
    suspend fun process(notificationId: Long)
}
