package com.doktortop.app.demo

import android.content.Context
import com.doktortop.app.data.SearchState
import java.util.concurrent.atomic.AtomicInteger

enum class DemoEntryOrigin {
    NONE,
    LOGIN,
    HOME,
    ACCOUNT,
    COLD_RESUME
}

enum class DemoBackAction {
    EXIT_TO_LOGIN,
    EXIT_TO_PREVIOUS_PRODUCTION
}

/**
 * Isolated Demo Mode state manager.
 * Uses its own SharedPreferences file ("doctortop_demo_mode_v51") and NEVER touches
 * production server URL, production JWT sessions, or production offline caches.
 * Fails closed until initialized so uninitialized states cannot leak remote calls.
 * Tracks exact entry origin so Back navigation always restores a clean, consistent mode.
 */
object DemoModeManager {
    private const val PREFS_FILE = "doctortop_demo_mode_v51"
    private const val KEY_ACTIVE = "demo_sandbox_active"
    private const val KEY_ORIGIN = "demo_entry_origin"

    @Volatile private var initialized: Boolean = false
    @Volatile private var active: Boolean = false
    @Volatile private var origin: DemoEntryOrigin = DemoEntryOrigin.NONE
    private val modeEpoch = AtomicInteger(0)

    fun init(ctx: Context) {
        val sp = ctx.applicationContext.getSharedPreferences(PREFS_FILE, Context.MODE_PRIVATE)
        active = sp.getBoolean(KEY_ACTIVE, false)
        val rawOrigin = sp.getString(KEY_ORIGIN, DemoEntryOrigin.NONE.name)
        origin = DemoEntryOrigin.entries.find { it.name == rawOrigin } ?: DemoEntryOrigin.NONE
        if (active && origin == DemoEntryOrigin.NONE) {
            origin = DemoEntryOrigin.COLD_RESUME
        }
        initialized = true
    }

    /** Test-only initializer for deterministic JVM unit tests without Android Context. */
    fun initForTest(demoActive: Boolean, entryOrigin: DemoEntryOrigin = if (demoActive) DemoEntryOrigin.LOGIN else DemoEntryOrigin.NONE) {
        active = demoActive
        origin = if (demoActive) entryOrigin else DemoEntryOrigin.NONE
        initialized = true
        modeEpoch.incrementAndGet()
    }

    /** Test-only helper to verify fail-closed behavior before initialization. */
    fun resetInitializationForTest() {
        initialized = false
        active = false
        origin = DemoEntryOrigin.NONE
    }

    fun isInitialized(): Boolean = initialized

    fun isDemoMode(): Boolean = initialized && active

    fun isDemoMode(ctx: Context): Boolean {
        if (!initialized) init(ctx)
        return active
    }

    fun entryOrigin(): DemoEntryOrigin = origin

    fun entryOrigin(ctx: Context): DemoEntryOrigin {
        if (!initialized) init(ctx)
        return origin
    }

    fun currentEpoch(): Int = modeEpoch.get()

    fun enterDemoMode(ctx: Context, entryOrigin: DemoEntryOrigin = DemoEntryOrigin.LOGIN) {
        val resolvedOrigin = if (entryOrigin == DemoEntryOrigin.NONE) DemoEntryOrigin.LOGIN else entryOrigin
        ctx.applicationContext.getSharedPreferences(PREFS_FILE, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_ACTIVE, true)
            .putString(KEY_ORIGIN, resolvedOrigin.name)
            .apply()
        active = true
        origin = resolvedOrigin
        initialized = true
        modeEpoch.incrementAndGet()
        // Invalidate production-derived in-memory search/filter UI state immediately
        SearchState.reset("")
    }

    fun markColdResumeIfActive(ctx: Context) {
        if (!initialized) init(ctx)
        if (!active) return
        origin = DemoEntryOrigin.COLD_RESUME
        ctx.applicationContext.getSharedPreferences(PREFS_FILE, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_ORIGIN, DemoEntryOrigin.COLD_RESUME.name)
            .apply()
    }

    fun exitDemoMode(ctx: Context) {
        ctx.applicationContext.getSharedPreferences(PREFS_FILE, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_ACTIVE, false)
            .putString(KEY_ORIGIN, DemoEntryOrigin.NONE.name)
            .apply()
        active = false
        origin = DemoEntryOrigin.NONE
        initialized = true
        modeEpoch.incrementAndGet()
        SearchState.reset("")
    }

    /**
     * Pure deterministic navigation policy when pressing Back from InnovationCenterActivity.
     * - Entered from LOGIN (or cold-resumed without a production session) -> exit Demo Mode & go to Login.
     * - Entered from HOME or ACCOUNT (or cold-resumed with an active production session) -> exit Demo Mode & restore previous production state cleanly.
     */
    fun resolveBackNavigation(entryOrigin: DemoEntryOrigin, hasProductionSession: Boolean): DemoBackAction {
        return when (entryOrigin) {
            DemoEntryOrigin.HOME, DemoEntryOrigin.ACCOUNT -> {
                if (hasProductionSession) DemoBackAction.EXIT_TO_PREVIOUS_PRODUCTION else DemoBackAction.EXIT_TO_LOGIN
            }
            DemoEntryOrigin.LOGIN, DemoEntryOrigin.NONE -> DemoBackAction.EXIT_TO_LOGIN
            DemoEntryOrigin.COLD_RESUME -> {
                if (hasProductionSession) DemoBackAction.EXIT_TO_PREVIOUS_PRODUCTION else DemoBackAction.EXIT_TO_LOGIN
            }
        }
    }

    /** Production offline cache MUST NEVER be exposed while Demo Mode is active. */
    fun shouldAllowProductionCache(demoActive: Boolean = isDemoMode()): Boolean = !demoActive
}

class DemoNetworkBlockedException(
    val url: String,
    message: String = "Remote network requests are blocked while Demo Mode is active."
) : SecurityException(message)

/**
 * Central network boundary guard enforced before EVERY remote HTTP/SSE/tile transport invocation.
 * - Fails closed if DemoModeManager has not been initialized.
 * - Hard-blocks ALL remote requests when Demo Mode is active (zero silent fallback to production).
 */
object DemoNetworkPolicy {
    fun isRemoteAllowed(): Boolean {
        if (!DemoModeManager.isInitialized()) return false
        return !DemoModeManager.isDemoMode()
    }

    fun assertRemoteAllowed(targetUrl: String) {
        if (!DemoModeManager.isInitialized()) {
            throw DemoNetworkBlockedException(
                targetUrl,
                "Network blocked: DemoModeManager not yet initialized (fail-closed policy)."
            )
        }
        if (DemoModeManager.isDemoMode()) {
            throw DemoNetworkBlockedException(
                targetUrl,
                "Network blocked in Demo Mode: remote call to $targetUrl is prohibited."
            )
        }
    }
}
