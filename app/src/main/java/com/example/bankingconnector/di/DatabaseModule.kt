package com.example.bankingconnector.di

import android.content.Context
import androidx.room.Room
import com.example.bankingconnector.data.AppDatabase
import com.example.bankingconnector.data.ClaudeUsageDao
import com.example.bankingconnector.data.MIGRATION_1_2
import com.example.bankingconnector.data.MIGRATION_2_3
import com.example.bankingconnector.data.MIGRATION_3_4
import com.example.bankingconnector.data.MIGRATION_4_5
import com.example.bankingconnector.data.MIGRATION_5_6
import com.example.bankingconnector.data.MonitoredAppDao
import com.example.bankingconnector.data.NotificationDao
import com.example.bankingconnector.data.OutboxDao
import com.example.bankingconnector.data.RuleDao
import com.example.bankingconnector.data.TransactionDao
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object DatabaseModule {

    @Provides
    @Singleton
    fun provideDatabase(@ApplicationContext context: Context): AppDatabase =
        Room.databaseBuilder(context, AppDatabase::class.java, "connector.db")
            .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6)
            .build()

    @Provides
    fun provideNotificationDao(db: AppDatabase): NotificationDao = db.notifications()

    @Provides
    fun provideMonitoredAppDao(db: AppDatabase): MonitoredAppDao = db.apps()

    @Provides
    fun provideRuleDao(db: AppDatabase): RuleDao = db.rules()

    @Provides
    fun provideTransactionDao(db: AppDatabase): TransactionDao = db.transactions()

    @Provides
    fun provideOutboxDao(db: AppDatabase): OutboxDao = db.outbox()

    @Provides
    fun provideClaudeUsageDao(db: AppDatabase): ClaudeUsageDao = db.claudeUsage()
}
