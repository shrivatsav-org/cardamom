package com.shrivatsav.cardamom

import android.os.SystemClock
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

interface LockSettingsStore {
    val onboarded: Boolean
    var lockEnabled: Boolean
    var lockTimeoutSeconds: Long
    var screenSecurity: Boolean
}

internal class PrefsLockSettingsStore(private val prefs: Prefs) : LockSettingsStore {
    override val onboarded: Boolean
        get() = prefs.onboarded
    override var lockEnabled: Boolean
        get() = prefs.lockEnabled
        set(value) { prefs.lockEnabled = value }
    override var lockTimeoutSeconds: Long
        get() = prefs.lockTimeoutSeconds
        set(value) { prefs.lockTimeoutSeconds = value }
    override var screenSecurity: Boolean
        get() = prefs.screenSecurity
        set(value) { prefs.screenSecurity = value }
}

/**
 * Manages app lock state, lock timeout configuration, screen-security preference,
 * and background/foreground lock lifecycle (including bounded external-intent skips).
 */
class AppLockManager(
    private val store: LockSettingsStore,
    private val isOnboarded: () -> Boolean = { store.onboarded },
    private val elapsedClock: () -> Long = { SystemClock.elapsedRealtime() },
) {
    var pendingLock by mutableStateOf(store.lockEnabled)
    var lockEnabled by mutableStateOf(store.lockEnabled)
    var locked by mutableStateOf(store.onboarded && store.lockEnabled)
    var lockTimeout by mutableStateOf(
        LockTimeout.values().firstOrNull { it.seconds == store.lockTimeoutSeconds } ?: LockTimeout.IMMEDIATELY
    )
    var screenSecurity by mutableStateOf(store.screenSecurity)

    private var backgroundTimestamp: Long = -1L
    private var externalRequestAtMs: Long = -1L
    private var ignoringExternalCycle = false

    fun setPendingSecurity(lock: Boolean) {
        pendingLock = lock
        lockEnabled = lock
    }

    fun applyOnboardingLock(lock: Boolean) {
        pendingLock = lock
        lockEnabled = lock
        store.lockEnabled = lock
    }

    fun setLock(enabled: Boolean) {
        lockEnabled = enabled
        store.lockEnabled = enabled
    }

    fun updateLockTimeout(timeout: LockTimeout) {
        lockTimeout = timeout
        store.lockTimeoutSeconds = timeout.seconds
    }

    fun updateScreenSecurity(enabled: Boolean) {
        screenSecurity = enabled
        store.screenSecurity = enabled
    }

    private fun consumeValidExternalSkip(nowMs: Long = elapsedClock()): Boolean {
        val requestedAt = externalRequestAtMs
        externalRequestAtMs = -1L
        return requestedAt >= 0L && (nowMs - requestedAt) in 0L..EXTERNAL_SKIP_TIMEOUT_MS
    }

    /** Mark that an external activity (picker/share/browser) is about to open so the next background cycle won't re-lock. */
    fun external() {
        externalRequestAtMs = elapsedClock()
    }

    fun lockNow() {
        if (consumeValidExternalSkip()) {
            ignoringExternalCycle = true
            return
        }
        if (lockEnabled && isOnboarded()) locked = true
    }

    fun onBackground() {
        val now = elapsedClock()
        backgroundTimestamp = now
        if (consumeValidExternalSkip(now)) {
            ignoringExternalCycle = true
            return
        }
        ignoringExternalCycle = false
        if (lockTimeout == LockTimeout.IMMEDIATELY) {
            lockNow()
        }
    }

    fun onForeground() {
        val now = elapsedClock()
        if (ignoringExternalCycle || consumeValidExternalSkip(now)) {
            ignoringExternalCycle = false
            backgroundTimestamp = -1L
            return
        }
        if (lockEnabled && isOnboarded() && !locked && backgroundTimestamp >= 0L) {
            val elapsedSec = (now - backgroundTimestamp) / 1000
            if (elapsedSec >= lockTimeout.seconds) {
                locked = true
            }
        }
        backgroundTimestamp = -1L
    }

    fun reset() {
        pendingLock = false
        lockEnabled = false
        locked = false
        lockTimeout = LockTimeout.IMMEDIATELY
        screenSecurity = false
        backgroundTimestamp = -1L
        externalRequestAtMs = -1L
        ignoringExternalCycle = false
    }

    companion object {
        const val EXTERNAL_SKIP_TIMEOUT_MS = 5_000L
    }
}
