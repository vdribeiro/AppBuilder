package com.app.builder.data.database

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import com.app.builder.core.telemetry.Telemetry

/**
 * The tab holding the database Web Lock owns the database; the browser releases the lock when that tab closes.
 * A tab that does not own it waits for the lock, so it owns the database once the owner closes, and [take] steals the lock from the owner.
 * A tab whose lock is stolen waits for it again. A browser without Web Locks owns the database in every tab.
 */
actual object DatabaseOwnership {

    /** Backing state for [owned]. */
    private val _owned: MutableStateFlow<Boolean?> = MutableStateFlow(value = null)

    actual val owned: StateFlow<Boolean?> by lazy {
        request(mode = LockMode.IF_AVAILABLE)
        _owned.asStateFlow()
    }

    /** The abort controller of the current lock request. */
    private var controller: JsAny? = null

    /** Identifies the current lock request; callbacks of earlier requests are ignored. */
    private var generation: Int = 0

    actual fun take() {
        owned
        request(mode = LockMode.STEAL)
    }

    /**
     * Replaces the current lock request with a new one.
     *
     * @param mode How the lock is requested.
     */
    private fun request(mode: LockMode) {
        val current = ++generation
        abortLockRequest(controller = controller)
        var held = false
        controller = requestLock(
            name = LOCK_NAME,
            mode = mode.ordinal,
            onAcquired = {
                if (current == generation) {
                    held = true
                    Telemetry.info(tag = TAG, message = "Database owned")
                    _owned.value = true
                }
            },
            onReleased = {
                if (current == generation) {
                    Telemetry.info(tag = TAG, message = "Database owned by another tab")
                    _owned.value = false
                    if (held || mode != LockMode.WAIT) request(mode = LockMode.WAIT)
                }
            }
        )
    }

    /** How a lock is requested. The ordinals are read by [requestLock]. */
    private enum class LockMode {
        /** Granted only if no other tab holds the lock. */
        IF_AVAILABLE,

        /** Granted once no other tab holds the lock. */
        WAIT,

        /** Granted at once, releasing the lock from the tab holding it. */
        STEAL
    }

    private const val LOCK_NAME = "app-database"
    private const val TAG = "DatabaseOwnership"
}

/**
 * Requests the Web Lock [name], holding it until the tab closes or another tab steals it.
 *
 * @param name The name of the lock.
 * @param mode The ordinal of a [DatabaseOwnership] lock mode: if available, wait or steal.
 * @param onAcquired Called when the lock is granted, or at once when the browser has no Web Locks.
 * @param onReleased Called when the lock is not available, is stolen, or the request is aborted.
 * @return The abort controller of a waiting request, or `null` when the browser has no Web Locks.
 */
@JsFun(
    code = """(name, mode, onAcquired, onReleased) => {
        if (!navigator.locks) { onAcquired(); return null; }
        const controller = new AbortController();
        const options = mode === 0 ? { ifAvailable: true } : mode === 2 ? { steal: true } : { signal: controller.signal };
        navigator.locks.request(name, options, lock => {
            if (!lock) { onReleased(); return; }
            onAcquired();
            return new Promise(() => {});
        }).catch(() => onReleased());
        return controller;
    }"""
)
private external fun requestLock(name: String, mode: Int, onAcquired: () -> Unit, onReleased: () -> Unit): JsAny?

/**
 * Aborts a lock request that is still waiting. A granted lock is not affected.
 *
 * @param controller The abort controller of the request.
 */
@JsFun(code = """(controller) => { controller?.abort(); }""")
private external fun abortLockRequest(controller: JsAny?)
