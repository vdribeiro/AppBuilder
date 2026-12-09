package com.app.builder.ui.navigation

import kotlinx.atomicfu.locks.SynchronizedObject
import kotlinx.atomicfu.locks.synchronized
import androidx.compose.runtime.snapshots.Snapshot
import androidx.navigation3.runtime.NavBackStack
import androidx.navigation3.runtime.NavKey
import com.app.builder.core.telemetry.Telemetry

/** A [Router] implementation that uses a [NavBackStack] to navigate between screens. */
class Navigator(override val backStack: NavBackStack<NavKey>): Router {

    /** Guards navigation calls, which come from any thread. */
    private val lock = SynchronizedObject()

    override fun back(fallback: NavKey?) = synchronized(lock = lock) {
        Telemetry.info(tag = TAG, message = "Navigating back")
        when {
            read { backStack.size } > 1 -> backStack.removeLastOrNull()
            fallback != null -> {
                backStack.clear()
                backStack.add(element = fallback)
            }
        }
        Telemetry.info(tag = TAG, message = "Navigation stack: ${read { backStack.joinToString(separator = " -> ") }}")
    }

    override fun navigate(screen: NavKey, option: Router.NavOption) = synchronized(lock = lock) {
        Telemetry.info(tag = TAG, message = "Navigating to: $screen with option $option")
        when (option) {
            Router.NavOption.ADD -> backStack.add(element = screen)

            Router.NavOption.CLEAR -> {
                backStack.clear()
                backStack.add(element = screen)
            }

            Router.NavOption.REPLACE_FIRST -> {
                val index = read { backStack.indexOfFirst { it::class == screen::class } }
                if (index != -1) backStack.subList(fromIndex = index, toIndex = backStack.size).clear()
                backStack.add(element = screen)
            }

            Router.NavOption.REPLACE_LAST -> {
                val index = read { backStack.indexOfLast { it::class == screen::class } }
                if (index != -1) backStack.subList(fromIndex = index, toIndex = backStack.size).clear()
                backStack.add(element = screen)
            }

            Router.NavOption.SWAP -> {
                val index = read { backStack.indexOfLast { it::class == screen::class } }
                val screen = if (index != -1) backStack.removeAt(index = index) else screen
                backStack.add(element = screen)
            }

            Router.NavOption.POP -> {
                val index = read { backStack.indexOfLast { it::class == screen::class } }
                if (index != -1) backStack.subList(fromIndex = index + 1, toIndex = backStack.size).clear()
            }

            Router.NavOption.IGNORE -> {
                val last = read { backStack.lastOrNull() }
                if (last == null || last::class != screen::class) backStack.add(element = screen)
            }
        }
        Telemetry.info(tag = TAG, message = "Navigation stack: ${read { backStack.joinToString(separator = " -> ") }}")
    }

    override fun set(screens: List<NavKey>) = synchronized(lock = lock) {
        Telemetry.info(tag = TAG, message = "Setting the navigation stack")
        backStack.clear()
        backStack.addAll(elements = screens)
        Telemetry.info(tag = TAG, message = "Navigation stack: ${read { backStack.joinToString(separator = " -> ") }}")
    }

    /**
     * Runs [block] in a read-only snapshot of the current state, where changes made by other threads are not seen.
     *
     * @param T The type of the result.
     * @param block The reads to run.
     * @return The result of [block].
     */
    private fun <T> read(block: () -> T): T {
        val snapshot = Snapshot.takeSnapshot()
        return try {
            snapshot.enter(block = block)
        } finally {
            snapshot.dispose()
        }
    }

    companion object {
        private const val TAG = "Navigator"
    }
}
