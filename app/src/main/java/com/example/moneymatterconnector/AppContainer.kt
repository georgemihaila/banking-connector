package com.example.moneymatterconnector

import android.content.Context
import androidx.room.Room
import com.example.moneymatterconnector.data.AppDatabase
import com.example.moneymatterconnector.data.MIGRATION_1_2
import com.example.moneymatterconnector.data.MIGRATION_2_3
import com.example.moneymatterconnector.data.MIGRATION_3_4
import com.example.moneymatterconnector.data.Settings
import com.example.moneymatterconnector.net.ClaudeClassifier
import com.example.moneymatterconnector.net.MoneyMatterClient
import com.example.moneymatterconnector.pipeline.NotificationProcessor
import com.example.moneymatterconnector.pipeline.OutboxSender
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit

/** Hand-written dependency container. Everything the app needs lives here. */
class AppContainer(context: Context) {
    private val appContext = context.applicationContext

    val db: AppDatabase by lazy {
        Room.databaseBuilder(appContext, AppDatabase::class.java, "connector.db")
            .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4)
            .build()
    }

    val settings: Settings by lazy { Settings(appContext) }

    private val http: OkHttpClient by lazy {
        OkHttpClient.Builder().callTimeout(60, TimeUnit.SECONDS).build()
    }

    /** Built fresh each time so changed credentials take effect immediately. */
    fun moneyMatter(): MoneyMatterClient = MoneyMatterClient(settings.serverUrl, settings.email, settings.password)

    fun classifier(): ClaudeClassifier = ClaudeClassifier(http, settings.claudeKey, settings.claudeModel)

    val processor: NotificationProcessor by lazy { NotificationProcessor(this, appContext) }

    val sender: OutboxSender by lazy { OutboxSender(this) }
}
