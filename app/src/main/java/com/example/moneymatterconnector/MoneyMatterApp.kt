package com.example.moneymatterconnector

import android.app.Application
import androidx.hilt.work.HiltWorkerFactory
import androidx.lifecycle.ProcessLifecycleOwner
import androidx.work.Configuration
import com.example.moneymatterconnector.security.AppLock
import com.example.moneymatterconnector.security.AppLockProcessObserver
import dagger.hilt.android.HiltAndroidApp
import javax.inject.Inject

@HiltAndroidApp
class MoneyMatterApp : Application(), Configuration.Provider {
    @Inject
    lateinit var workerFactory: HiltWorkerFactory

    @Inject
    lateinit var appLock: AppLock

    /** Starts the app lock's background timer for the whole process, so it sees the app leave and return. */
    override fun onCreate() {
        super.onCreate()
        ProcessLifecycleOwner.get().lifecycle.addObserver(AppLockProcessObserver(appLock))
    }

    /** WorkManager is set up here, not by the default initializer, so its workers can receive injected dependencies. */
    override val workManagerConfiguration: Configuration
        get() = Configuration.Builder().setWorkerFactory(workerFactory).build()
}
