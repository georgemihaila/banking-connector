package com.example.moneymatterconnector.di

import android.content.Context
import androidx.room.Room
import com.example.moneymatterconnector.data.AppDatabase
import com.example.moneymatterconnector.data.MIGRATION_1_2
import com.example.moneymatterconnector.data.MIGRATION_2_3
import com.example.moneymatterconnector.data.MIGRATION_3_4
import com.example.moneymatterconnector.data.MIGRATION_4_5
import com.example.moneymatterconnector.data.MonitoredAppDao
import com.example.moneymatterconnector.data.NotificationDao
import com.example.moneymatterconnector.data.OutboxDao
import com.example.moneymatterconnector.data.RuleDao
import com.example.moneymatterconnector.data.TransactionDao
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
            .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5)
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
}
