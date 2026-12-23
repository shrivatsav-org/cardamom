package com.shrivatsav.cardamom

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AppLockManagerTest {

    private class FakeLockSettingsStore(
        override var onboarded: Boolean = true,
        override var lockEnabled: Boolean = true,
        override var lockTimeoutSeconds: Long = LockTimeout.IMMEDIATELY.seconds,
        override var screenSecurity: Boolean = false,
    ) : LockSettingsStore

    @Test
    fun startsLockedOnlyWhenOnboardedAndLockEnabled() {
        val lockedStore = FakeLockSettingsStore(onboarded = true, lockEnabled = true)
        assertTrue(AppLockManager(lockedStore).locked)

        val notOnboarded = FakeLockSettingsStore(onboarded = false, lockEnabled = true)
        assertFalse(AppLockManager(notOnboarded).locked)

        val lockOff = FakeLockSettingsStore(onboarded = true, lockEnabled = false)
        assertFalse(AppLockManager(lockOff).locked)
    }

    @Test
    fun immediateTimeoutLocksOnBackgroundThenForeground() {
        var nowMs = 1_000L
        val manager = AppLockManager(
            FakeLockSettingsStore(lockTimeoutSeconds = LockTimeout.IMMEDIATELY.seconds),
            elapsedClock = { nowMs },
        )
        manager.locked = false

        manager.onBackground()
        assertTrue(manager.locked)

        nowMs += 500L
        manager.onForeground()
        assertTrue(manager.locked)
    }

    @Test
    fun externalSkipPreventsLockEvenWithImmediateTimeoutAcrossFullCycle() {
        var nowMs = 2_000L
        val manager = AppLockManager(
            FakeLockSettingsStore(lockTimeoutSeconds = LockTimeout.IMMEDIATELY.seconds),
            elapsedClock = { nowMs },
        )
        manager.locked = false

        manager.external()
        nowMs += 200L
        manager.onBackground()
        assertFalse(manager.locked)

        // User spends 20 seconds in file picker before returning.
        nowMs += 20_000L
        manager.onForeground()
        assertFalse(manager.locked)

        // Subsequent normal backgrounding must lock again.
        nowMs += 1_000L
        manager.onBackground()
        assertTrue(manager.locked)
    }

    @Test
    fun expiredExternalFlagDoesNotSkipLaterBackgroundLock() {
        var nowMs = 10_000L
        val manager = AppLockManager(
            FakeLockSettingsStore(lockTimeoutSeconds = LockTimeout.IMMEDIATELY.seconds),
            elapsedClock = { nowMs },
        )
        manager.locked = false

        manager.external()
        // Activity never actually backgrounded; 6 seconds pass (> 5s window).
        nowMs += AppLockManager.EXTERNAL_SKIP_TIMEOUT_MS + 1_000L
        manager.onBackground()
        assertTrue(manager.locked)
    }

    @Test
    fun timedLockUsesMonotonicElapsedClockAndRespectsThreshold() {
        var nowMs = 50_000L
        val manager = AppLockManager(
            FakeLockSettingsStore(lockTimeoutSeconds = LockTimeout.SECS_15.seconds),
            elapsedClock = { nowMs },
        )
        manager.locked = false

        // Leave for 14 seconds -> should stay unlocked.
        manager.onBackground()
        assertFalse(manager.locked)
        nowMs += 14_000L
        manager.onForeground()
        assertFalse(manager.locked)

        // Leave for 15 seconds -> should lock.
        manager.onBackground()
        nowMs += 15_000L
        manager.onForeground()
        assertTrue(manager.locked)
    }

    @Test
    fun lockNowRespectsOnboardedAndLockEnabled() {
        val store = FakeLockSettingsStore(onboarded = false, lockEnabled = true)
        val manager = AppLockManager(store)
        manager.lockNow()
        assertFalse(manager.locked)

        store.onboarded = true
        manager.setLock(false)
        manager.lockNow()
        assertFalse(manager.locked)

        manager.setLock(true)
        manager.lockNow()
        assertTrue(manager.locked)
    }

    @Test
    fun updateSettingsAndResetRestoreDefaults() {
        val store = FakeLockSettingsStore(
            onboarded = true,
            lockEnabled = true,
            lockTimeoutSeconds = LockTimeout.MIN_5.seconds,
            screenSecurity = true,
        )
        val manager = AppLockManager(store)
        assertEquals(LockTimeout.MIN_5, manager.lockTimeout)
        assertTrue(manager.screenSecurity)

        manager.updateLockTimeout(LockTimeout.MIN_1)
        assertEquals(LockTimeout.MIN_1, manager.lockTimeout)
        assertEquals(LockTimeout.MIN_1.seconds, store.lockTimeoutSeconds)

        manager.updateScreenSecurity(false)
        assertFalse(manager.screenSecurity)
        assertFalse(store.screenSecurity)

        manager.reset()
        assertFalse(manager.pendingLock)
        assertFalse(manager.lockEnabled)
        assertFalse(manager.locked)
        assertEquals(LockTimeout.IMMEDIATELY, manager.lockTimeout)
        assertFalse(manager.screenSecurity)
    }
}
