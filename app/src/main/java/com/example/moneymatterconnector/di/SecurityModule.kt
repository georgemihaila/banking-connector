package com.example.moneymatterconnector.di

import com.example.moneymatterconnector.security.AppLockClock
import com.example.moneymatterconnector.security.AppLockStore
import com.example.moneymatterconnector.security.SettingsAppLockStore
import com.example.moneymatterconnector.security.SystemAppLockClock
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent

@Module
@InstallIn(SingletonComponent::class)
abstract class SecurityModule {

    @Binds
    abstract fun bindAppLockStore(impl: SettingsAppLockStore): AppLockStore

    @Binds
    abstract fun bindAppLockClock(impl: SystemAppLockClock): AppLockClock
}
