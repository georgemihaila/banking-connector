package com.example.moneymatterconnector.security

import com.example.moneymatterconnector.data.Settings
import javax.inject.Inject

/** Everything the app lock keeps on disk. [pinRecord] is null when no PIN is set. */
data class StoredAppLock(
    val mode: AppLockMode = AppLockMode.OFF,
    val grace: LockGrace = LockGrace.THIRTY_SECONDS,
    val pinRecord: String? = null,
    val failedAttempts: Int = 0,
    val lockedUntil: Long = 0L,
)

/** Where [AppLock] keeps its settings. A seam so the lock logic can be tested without encrypted storage. */
interface AppLockStore {
    fun load(): StoredAppLock
    fun save(value: StoredAppLock)
}

/** Keeps the app lock in the encrypted settings. */
class SettingsAppLockStore @Inject constructor(private val settings: Settings) : AppLockStore {
    override fun load(): StoredAppLock = StoredAppLock(
        mode = settings.appLockMode,
        grace = settings.appLockGrace,
        pinRecord = settings.appLockPinRecord.ifEmpty { null },
        failedAttempts = settings.appLockFailedAttempts,
        lockedUntil = settings.appLockLockedUntil,
    )

    override fun save(value: StoredAppLock) {
        settings.appLockMode = value.mode
        settings.appLockGrace = value.grace
        settings.appLockPinRecord = value.pinRecord.orEmpty()
        settings.appLockFailedAttempts = value.failedAttempts
        settings.appLockLockedUntil = value.lockedUntil
    }
}
