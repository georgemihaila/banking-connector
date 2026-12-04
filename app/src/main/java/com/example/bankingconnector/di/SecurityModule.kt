package com.example.bankingconnector.di

import com.example.bankingconnector.security.AppLockClock
import com.example.bankingconnector.security.AppLockStore
import com.example.bankingconnector.security.SettingsAppLockStore
import com.example.bankingconnector.security.SystemAppLockClock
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
