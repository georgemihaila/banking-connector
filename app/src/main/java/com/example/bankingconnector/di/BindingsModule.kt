package com.example.bankingconnector.di

import com.example.bankingconnector.data.repository.DevicePermissions
import com.example.bankingconnector.data.repository.DeviceStatus
import com.example.bankingconnector.data.repository.MonitoredAppSource
import com.example.bankingconnector.data.repository.AppRepository
import com.example.bankingconnector.data.repository.RoomSetupProbe
import com.example.bankingconnector.data.repository.SetupProbe
import com.example.bankingconnector.data.repository.SetupStore
import com.example.bankingconnector.data.repository.SettingsSetupStore
import com.example.bankingconnector.net.ClaudeKeyCheck
import com.example.bankingconnector.net.HttpClaudeKeyCheck
import com.example.bankingconnector.pipeline.NotificationHandler
import com.example.bankingconnector.pipeline.NotificationProcessor
import com.example.bankingconnector.pipeline.OutcomeNotifier
import com.example.bankingconnector.pipeline.SendFailureNotices
import com.example.bankingconnector.work.SendScheduler
import com.example.bankingconnector.work.WorkManagerSendScheduler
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

    @Binds
    abstract fun bindClaudeKeyCheck(impl: HttpClaudeKeyCheck): ClaudeKeyCheck
}
