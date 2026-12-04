package com.example.moneymatterconnector.security

import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.min

/** How the app unlocks. [OFF] opens the app without asking. The other modes always have a PIN. */
enum class AppLockMode { OFF, BIOMETRIC_OR_PIN, PIN }

/** How long the app may stay in the background before it asks again on return. */
enum class LockGrace(val millis: Long) {
    IMMEDIATELY(0L),
    THIRTY_SECONDS(30_000L),
    ONE_MINUTE(60_000L),
    FIVE_MINUTES(300_000L),
}

/** What the UI shows. [mode] is [AppLockMode.OFF] when no PIN is set, so the lock can never lock the user out. */
data class AppLockState(
    val mode: AppLockMode,
    val grace: LockGrace,
    val hasPin: Boolean,
    val locked: Boolean,
    /** Wall-clock time (ms) until which PIN entry is refused. 0 when there is no lockout. */
    val lockedUntil: Long,
)

/** The outcome of checking a PIN. */
sealed interface PinResult {
    data object Accepted : PinResult

    /** A wrong PIN, with the tries left before the first pause. */
    data class Wrong(val attemptsLeft: Int) : PinResult

    /** PIN entry is paused for [remainingMs]. */
    data class LockedOut(val remainingMs: Long) : PinResult
}

/**
 * How long PIN entry is paused after wrong PINs. The first [FREE_ATTEMPTS] wrong PINs are free. From then on each
 * wrong PIN doubles the pause, starting at 30 seconds and never going past 15 minutes.
 */
object LockoutPolicy {
    const val FREE_ATTEMPTS = 5
    private const val BASE_MS = 30_000L
    private const val MAX_MS = 15 * 60_000L
    private const val MAX_DOUBLINGS = 20

    /** The pause after [failures] wrong PINs in a row. 0 while under the limit. */
    fun lockoutAfter(failures: Int): Long {
        if (failures < FREE_ATTEMPTS) return 0L
        val doublings = (failures - FREE_ATTEMPTS).coerceAtMost(MAX_DOUBLINGS)
        return min(BASE_MS shl doublings, MAX_MS)
    }
}

/** The current time in ms. A seam so tests can move time. */
fun interface AppLockClock {
    fun nowMillis(): Long
}

class SystemAppLockClock @Inject constructor() : AppLockClock {
    override fun nowMillis(): Long = System.currentTimeMillis()
}

/**
 * The app lock: its mode, grace period and PIN, and whether the app is locked right now.
 *
 * The app starts locked when a mode is on. It locks again when it returns to the foreground after the grace period
 * (see [onBackgrounded] and [onForegrounded]). Settings are read once and kept in memory, and every change is written
 * through to [AppLockStore]. Changes are serialised, so PIN checks and setup changes never interleave.
 */
@Singleton
class AppLock @Inject constructor(
    private val store: AppLockStore,
    private val clock: AppLockClock,
) {
    private val mutex = Mutex()
    private var stored: StoredAppLock = store.load()
    private var backgroundedAt: Long? = null
    private val _state = MutableStateFlow(stateOf(stored, locked = true))

    val state: StateFlow<AppLockState> = _state.asStateFlow()

    fun now(): Long = clock.nowMillis()

    /** The whole app went to the background. Starts the grace period. */
    fun onBackgrounded() {
        backgroundedAt = now()
    }

    /** The app came back to the foreground. Locks it if it was away for longer than the grace period. */
    fun onForegrounded() {
        val leftAt = backgroundedAt ?: return
        backgroundedAt = null
        val current = _state.value
        if (current.mode != AppLockMode.OFF && !current.locked && now() - leftAt >= current.grace.millis) {
            _state.value = current.copy(locked = true)
        }
    }

    /**
     * Checks [pin]. A right PIN unlocks the app and clears the wrong-PIN count. Settings also use this to confirm the
     * user before a change. Refused while locked out, even for the right PIN.
     *
     * @throws IllegalStateException when no PIN is set.
     */
    suspend fun submitPin(pin: String): PinResult = mutex.withLock {
        val current = stored
        val record = checkNotNull(current.pinRecord) { "No PIN is set" }
        val now = now()
        val remaining = current.lockedUntil - now
        if (remaining > 0) {
            PinResult.LockedOut(remaining)
        } else if (withContext(Dispatchers.Default) { PinHasher.matches(pin, record) }) {
            commit(current.copy(failedAttempts = 0, lockedUntil = 0L), locked = false)
            PinResult.Accepted
        } else {
            val failures = current.failedAttempts + 1
            val pause = LockoutPolicy.lockoutAfter(failures)
            commit(current.copy(failedAttempts = failures, lockedUntil = if (pause > 0) now + pause else 0L))
            if (pause > 0) PinResult.LockedOut(pause) else PinResult.Wrong(LockoutPolicy.FREE_ATTEMPTS - failures)
        }
    }

    /**
     * A fingerprint matched while the app is locked. Opens it. Only the biometric mode accepts this, and it does not
     * change the PIN count.
     */
    fun unlockWithBiometrics() {
        val current = _state.value
        if (current.mode == AppLockMode.BIOMETRIC_OR_PIN) _state.value = current.copy(locked = false)
    }

    /**
     * Sets the mode. [AppLockMode.OFF] turns the lock off and forgets the PIN. Any other mode needs a PIN: [newPin]
     * sets or replaces it, and null keeps the one already set. The caller confirms the user first when the lock is on.
     *
     * @throws IllegalArgumentException when [newPin] is not 4 to 8 digits.
     * @throws IllegalArgumentException when a mode needs a PIN and none is set or given.
     */
    suspend fun applySetup(mode: AppLockMode, newPin: String?) = mutex.withLock {
        val current = stored
        if (mode == AppLockMode.OFF) {
            commit(StoredAppLock(mode = AppLockMode.OFF, grace = current.grace), locked = false)
        } else {
            val record = if (newPin != null) {
                require(PinHasher.isValidPin(newPin)) { "A PIN is 4 to 8 digits" }
                withContext(Dispatchers.Default) { PinHasher.newRecord(newPin) }
            } else {
                requireNotNull(current.pinRecord) { "A PIN is needed to turn the app lock on" }
            }
            val changed = newPin != null
            commit(
                current.copy(
                    mode = mode,
                    pinRecord = record,
                    failedAttempts = if (changed) 0 else current.failedAttempts,
                    lockedUntil = if (changed) 0L else current.lockedUntil,
                ),
            )
        }
    }

    /** Sets how long the app may be in the background before it locks. */
    suspend fun setGrace(grace: LockGrace) = mutex.withLock {
        commit(stored.copy(grace = grace))
    }

    private fun commit(new: StoredAppLock, locked: Boolean = _state.value.locked) {
        stored = new
        store.save(new)
        _state.value = stateOf(new, locked)
    }

    private fun stateOf(s: StoredAppLock, locked: Boolean): AppLockState {
        val mode = if (s.pinRecord == null) AppLockMode.OFF else s.mode
        return AppLockState(
            mode = mode,
            grace = s.grace,
            hasPin = s.pinRecord != null,
            locked = locked && mode != AppLockMode.OFF,
            lockedUntil = s.lockedUntil,
        )
    }
}

/**
 * Reports the whole app going to the background and coming back to [AppLock]. Register it once, with the process
 * lifecycle, so a configuration change (rotation) does not count as leaving the app.
 */
class AppLockProcessObserver(private val appLock: AppLock) : DefaultLifecycleObserver {
    override fun onStop(owner: LifecycleOwner) = appLock.onBackgrounded()

    override fun onStart(owner: LifecycleOwner) = appLock.onForegrounded()
}
