package com.example.moneymatterconnector.di

import com.example.moneymatterconnector.data.repository.DevicePermissions
import com.example.moneymatterconnector.data.repository.DeviceStatus
import com.example.moneymatterconnector.data.repository.MonitoredAppSource
import com.example.moneymatterconnector.data.repository.AppRepository
import com.example.moneymatterconnector.data.repository.RoomSetupProbe
import com.example.moneymatterconnector.data.repository.SetupProbe
import com.example.moneymatterconnector.data.repository.SetupStore
import com.example.moneymatterconnector.data.repository.SettingsSetupStore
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

    @Binds
    abstract fun bindSetupStore(impl: SettingsSetupStore): SetupStore

    @Binds
    abstract fun bindSetupProbe(impl: RoomSetupProbe): SetupProbe

    @Binds
    abstract fun bindDevicePermissions(impl: DeviceStatus): DevicePermissions

    @Binds
    abstract fun bindMonitoredAppSource(impl: AppRepository): MonitoredAppSource
}
