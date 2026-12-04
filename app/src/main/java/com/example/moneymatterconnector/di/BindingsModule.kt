package com.example.moneymatterconnector.di

import com.example.moneymatterconnector.pipeline.NotificationHandler
import com.example.moneymatterconnector.pipeline.NotificationProcessor
import com.example.moneymatterconnector.pipeline.OutcomeNotifier
import com.example.moneymatterconnector.pipeline.SendFailureNotices
import com.example.moneymatterconnector.work.SendScheduler
import com.example.moneymatterconnector.work.WorkManagerSendScheduler
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent

@Module
@InstallIn(SingletonComponent::class)
abstract class BindingsModule {

    @Binds
    abstract fun bindNotificationHandler(impl: NotificationProcessor): NotificationHandler

    @Binds
    abstract fun bindSendScheduler(impl: WorkManagerSendScheduler): SendScheduler

    @Binds
    abstract fun bindSendFailureNotices(impl: OutcomeNotifier): SendFailureNotices
}
