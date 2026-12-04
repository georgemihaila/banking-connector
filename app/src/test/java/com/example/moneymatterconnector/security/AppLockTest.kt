package com.example.moneymatterconnector.security

import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class AppLockTest {

    private class FakeStore(var value: StoredAppLock = StoredAppLock()) : AppLockStore {
        override fun load(): StoredAppLock = value
        override fun save(value: StoredAppLock) {
            this.value = value
        }
    }

    private class FakeClock(var now: Long = 1_000_000L) : AppLockClock {
        override fun nowMillis(): Long = now
    }

    /** A lock whose stored PIN is [pin], in [mode]. */
    private fun storedWithPin(
        pin: String = "1234",
        mode: AppLockMode = AppLockMode.PIN,
        grace: LockGrace = LockGrace.THIRTY_SECONDS,
    ) = StoredAppLock(mode = mode, grace = grace, pinRecord = PinHasher.newRecord(pin))

    private class Harness(val store: FakeStore, val clock: FakeClock) {
        val lock = AppLock(store, clock)
    }

    private fun harness(stored: StoredAppLock = StoredAppLock(), clock: FakeClock = FakeClock()) =
        Harness(FakeStore(stored), clock)

    // Lockout policy

    @Test
    fun noPauseUnderTheFreeAttempts() {
        for (failures in 0 until LockoutPolicy.FREE_ATTEMPTS) assertEquals(0L, LockoutPolicy.lockoutAfter(failures))
    }

    @Test
    fun pauseStartsAt30SecondsAndDoublesWithEachWrongPin() {
        assertEquals(30_000L, LockoutPolicy.lockoutAfter(5))
        assertEquals(60_000L, LockoutPolicy.lockoutAfter(6))
        assertEquals(120_000L, LockoutPolicy.lockoutAfter(7))
        assertEquals(480_000L, LockoutPolicy.lockoutAfter(9))
    }

    @Test
    fun pauseIsCappedAtFifteenMinutesWithoutOverflow() {
        assertEquals(900_000L, LockoutPolicy.lockoutAfter(10))
        assertEquals(900_000L, LockoutPolicy.lockoutAfter(1_000))
        assertEquals(900_000L, LockoutPolicy.lockoutAfter(Int.MAX_VALUE))
    }

    // Starting state

    @Test
    fun lockIsOffByDefault() {
        val state = harness().lock.state.value
        assertEquals(AppLockMode.OFF, state.mode)
        assertFalse(state.locked)
        assertFalse(state.hasPin)
    }

    @Test
    fun appStartsLockedWhenAModeAndPinAreSet() {
        val state = harness(storedWithPin()).lock.state.value
        assertEquals(AppLockMode.PIN, state.mode)
        assertTrue(state.locked)
        assertTrue(state.hasPin)
    }

    @Test
    fun modeWithoutPinReadsAsOff() {
        // Without a PIN the lock could never be opened, so it is treated as off.
        val state = harness(StoredAppLock(mode = AppLockMode.BIOMETRIC_OR_PIN)).lock.state.value
        assertEquals(AppLockMode.OFF, state.mode)
        assertFalse(state.locked)
    }

    // Setting up

    @Test
    fun turningOnNeedsAPin() = runTest {
        val h = harness()
        try {
            h.lock.applySetup(AppLockMode.PIN, null)
            fail("expected a PIN to be required")
        } catch (expected: IllegalArgumentException) {
            assertEquals(AppLockMode.OFF, h.lock.state.value.mode)
        }
    }

    @Test
    fun pinMustBeFourToEightDigits() = runTest {
        val h = harness()
        try {
            h.lock.applySetup(AppLockMode.PIN, "123")
            fail("expected a short PIN to be refused")
        } catch (expected: IllegalArgumentException) {
            assertNull(h.store.value.pinRecord)
        }
    }

    @Test
    fun pinIsStoredAsAHashAndOpensTheApp() = runTest {
        val h = harness()
        h.lock.applySetup(AppLockMode.PIN, "4821")

        val record = checkNotNull(h.store.value.pinRecord)
        assertFalse(record.contains("4821"))
        assertTrue(h.lock.state.value.hasPin)
        assertEquals(AppLockMode.PIN, h.lock.state.value.mode)
        assertEquals(PinResult.Accepted, h.lock.submitPin("4821"))
    }

    @Test
    fun turningOffForgetsThePinAndUnlocks() = runTest {
        val h = harness(storedWithPin())
        assertTrue(h.lock.state.value.locked)

        h.lock.applySetup(AppLockMode.OFF, null)

        assertEquals(AppLockMode.OFF, h.lock.state.value.mode)
        assertFalse(h.lock.state.value.locked)
        assertNull(h.store.value.pinRecord)
    }

    @Test
    fun changingModeKeepsTheCurrentPinWhenNoneIsGiven() = runTest {
        val h = harness(storedWithPin(pin = "1234", mode = AppLockMode.PIN))

        h.lock.applySetup(AppLockMode.BIOMETRIC_OR_PIN, null)

        assertEquals(AppLockMode.BIOMETRIC_OR_PIN, h.lock.state.value.mode)
        assertEquals(PinResult.Accepted, h.lock.submitPin("1234"))
    }

    @Test
    fun changingThePinReplacesTheOldOneAndClearsTheWrongPinCount() = runTest {
        val h = harness(storedWithPin(pin = "1234"))
        h.lock.submitPin("0000")
        h.lock.submitPin("0000")

        h.lock.applySetup(AppLockMode.PIN, "9999")

        assertEquals(0, h.store.value.failedAttempts)
        // The old PIN no longer works, and the count starts again from the first wrong try.
        assertEquals(PinResult.Wrong(LockoutPolicy.FREE_ATTEMPTS - 1), h.lock.submitPin("1234"))
        assertEquals(PinResult.Accepted, h.lock.submitPin("9999"))
    }

    @Test
    fun graceChoiceIsSaved() = runTest {
        val h = harness(storedWithPin())
        h.lock.setGrace(LockGrace.FIVE_MINUTES)
        assertEquals(LockGrace.FIVE_MINUTES, h.lock.state.value.grace)
        assertEquals(LockGrace.FIVE_MINUTES, h.store.value.grace)
    }

    // Checking the PIN

    @Test
    fun rightPinUnlocks() = runTest {
        val h = harness(storedWithPin(pin = "2468"))
        assertEquals(PinResult.Accepted, h.lock.submitPin("2468"))
        assertFalse(h.lock.state.value.locked)
    }

    @Test
    fun wrongPinsCountDownAndThenPauseEntry() = runTest {
        val h = harness(storedWithPin(pin = "1234"))
        assertEquals(PinResult.Wrong(4), h.lock.submitPin("0000"))
        assertEquals(PinResult.Wrong(3), h.lock.submitPin("0000"))
        assertEquals(PinResult.Wrong(2), h.lock.submitPin("0000"))
        assertEquals(PinResult.Wrong(1), h.lock.submitPin("0000"))
        assertEquals(PinResult.LockedOut(30_000L), h.lock.submitPin("0000"))
        assertTrue(h.lock.state.value.locked)
    }

    @Test
    fun pauseRefusesTheRightPinUntilItEnds() = runTest {
        val clock = FakeClock()
        val h = harness(storedWithPin(pin = "1234"), clock)
        repeat(LockoutPolicy.FREE_ATTEMPTS) { h.lock.submitPin("0000") }

        clock.now += 10_000L
        assertEquals(PinResult.LockedOut(20_000L), h.lock.submitPin("1234"))

        clock.now += 20_000L
        assertEquals(PinResult.Accepted, h.lock.submitPin("1234"))
    }

    @Test
    fun eachWrongPinAfterAPauseLengthensIt() = runTest {
        val clock = FakeClock()
        val h = harness(storedWithPin(pin = "1234"), clock)
        repeat(LockoutPolicy.FREE_ATTEMPTS) { h.lock.submitPin("0000") }

        clock.now += 30_000L
        assertEquals(PinResult.LockedOut(60_000L), h.lock.submitPin("0000"))
    }

    @Test
    fun pauseSurvivesAProcessRestart() = runTest {
        val clock = FakeClock()
        val store = FakeStore(storedWithPin(pin = "1234"))
        val first = AppLock(store, clock)
        repeat(LockoutPolicy.FREE_ATTEMPTS) { first.submitPin("0000") }

        val afterRestart = AppLock(store, clock)
        assertEquals(PinResult.LockedOut(30_000L), afterRestart.submitPin("1234"))
    }

    @Test
    fun rightPinClearsTheWrongPinCount() = runTest {
        val h = harness(storedWithPin(pin = "1234"))
        repeat(3) { h.lock.submitPin("0000") }
        assertEquals(PinResult.Accepted, h.lock.submitPin("1234"))

        assertEquals(PinResult.Wrong(4), h.lock.submitPin("0000"))
    }

    // Locking when the app leaves and returns

    @Test
    fun returningWithinTheGracePeriodKeepsTheAppOpen() = runTest {
        val clock = FakeClock()
        val h = harness(storedWithPin(grace = LockGrace.THIRTY_SECONDS), clock)
        h.lock.submitPin("1234")

        h.lock.onBackgrounded()
        clock.now += 29_999L
        h.lock.onForegrounded()

        assertFalse(h.lock.state.value.locked)
    }

    @Test
    fun returningAfterTheGracePeriodLocks() = runTest {
        val clock = FakeClock()
        val h = harness(storedWithPin(grace = LockGrace.THIRTY_SECONDS), clock)
        h.lock.submitPin("1234")

        h.lock.onBackgrounded()
        clock.now += 30_000L
        h.lock.onForegrounded()

        assertTrue(h.lock.state.value.locked)
    }

    @Test
    fun immediateGraceLocksOnEveryReturn() = runTest {
        val clock = FakeClock()
        val h = harness(storedWithPin(grace = LockGrace.IMMEDIATELY), clock)
        h.lock.submitPin("1234")

        h.lock.onBackgrounded()
        h.lock.onForegrounded()

        assertTrue(h.lock.state.value.locked)
    }

    @Test
    fun oneMinuteGraceUsesItsOwnLength() = runTest {
        val clock = FakeClock()
        val h = harness(storedWithPin(grace = LockGrace.ONE_MINUTE), clock)
        h.lock.submitPin("1234")

        h.lock.onBackgrounded()
        clock.now += 59_000L
        h.lock.onForegrounded()
        assertFalse(h.lock.state.value.locked)

        h.lock.onBackgrounded()
        clock.now += 60_000L
        h.lock.onForegrounded()
        assertTrue(h.lock.state.value.locked)
    }

    @Test
    fun offNeverLocksOnReturn() = runTest {
        val clock = FakeClock()
        val h = harness(StoredAppLock(), clock)

        h.lock.onBackgrounded()
        clock.now += 10 * 60_000L
        h.lock.onForegrounded()

        assertFalse(h.lock.state.value.locked)
    }

    @Test
    fun returnWithoutLeavingDoesNotLock() = runTest {
        val h = harness(storedWithPin())
        h.lock.submitPin("1234")
        h.lock.onForegrounded()
        assertFalse(h.lock.state.value.locked)
    }

    // Fingerprint

    @Test
    fun fingerprintOpensOnlyInTheFingerprintMode() = runTest {
        val pinOnly = harness(storedWithPin(mode = AppLockMode.PIN))
        pinOnly.lock.unlockWithBiometrics()
        assertTrue(pinOnly.lock.state.value.locked)

        val withFingerprint = harness(storedWithPin(mode = AppLockMode.BIOMETRIC_OR_PIN))
        withFingerprint.lock.unlockWithBiometrics()
        assertFalse(withFingerprint.lock.state.value.locked)
    }

    @Test
    fun fingerprintUnlockDoesNotClearTheWrongPinCount() = runTest {
        val h = harness(storedWithPin(mode = AppLockMode.BIOMETRIC_OR_PIN, pin = "1234"))
        repeat(4) { h.lock.submitPin("0000") }
        h.lock.unlockWithBiometrics()

        assertEquals(PinResult.LockedOut(30_000L), h.lock.submitPin("0000"))
    }
}
