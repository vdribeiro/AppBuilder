package com.app.builder.test

import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeSource
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.job
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.test.TestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withTimeout
import io.ktor.server.testing.ApplicationTestBuilder
import io.ktor.server.testing.testApplication
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ProvidedValue
import androidx.compose.runtime.remember
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ComposeUiTestConfig
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.viewModelScope
import com.app.builder.core.config.ClientConfigs
import com.app.builder.core.config.ClientFlags
import com.app.builder.core.config.ServerConfigs
import com.app.builder.core.config.ServerFlags
import com.app.builder.core.coroutine.Dispatcher
import com.app.builder.core.coroutine.io
import com.app.builder.core.locale.DateTime
import com.app.builder.core.locale.MockClock
import com.app.builder.core.telemetry.MockLogger
import com.app.builder.core.telemetry.Telemetry
import com.app.builder.ui.lifecycle.OverridableLifecycleOwner

/** Class for defining test cases. It provides the shared hermetic testing environment by handling feature flags, configs, telemetry, the clock and coroutine dispatchers. */
abstract class SharedTestCase {

    /** Owns the stores created with [store], cleared at the end of each test. */
    private val viewModelStore = ViewModelStore()

    /** The jobs of the scopes of the owned stores, awaited at the end of each test once the stores are cleared. */
    private val storeJobs = mutableListOf<Job>()

    /** Clears the owned stores and waits for their work to stop. */
    private suspend fun clearStores() {
        viewModelStore.clear()
        storeJobs.joinAll()
        storeJobs.clear()
    }

    /** Resets feature flags and configs. */
    private fun resetConfigs() {
        ServerFlags.reset()
        ServerConfigs.reset()
        ClientFlags.reset()
        ClientConfigs.reset()
    }

    /** Resets the dispatchers. */
    private fun resetDispatchers() {
        Dispatcher.Main = Dispatchers.Main
        Dispatcher.Default = Dispatchers.Default
        Dispatcher.IO = io
        Dispatchers.resetMain()
    }

    /**
     * Resets the test environment.
     *
     * @param scope The coroutine scope to cancel.
     */
    private suspend fun reset(scope: CoroutineScope) {
        clearStores()
        afterTest()
        resetConfigs()
        Telemetry.engines = emptyList()
        scope.cancel()
        DateTime.clock = Clock.System
        DateTime.timeSource = TimeSource.Monotonic
    }

    /**
     * Sets up the test environment.
     *
     * @param dispatcher The dispatcher to set.
     */
    private suspend fun setup(dispatcher: TestDispatcher) {
        Dispatcher.Main = dispatcher
        Dispatcher.Default = dispatcher
        Dispatcher.IO = dispatcher
        Dispatchers.setMain(dispatcher = dispatcher)
        DateTime.clock = MockClock(scheduler = dispatcher.scheduler)
        DateTime.timeSource = dispatcher.scheduler.timeSource
        Telemetry.engines = listOf(MockLogger())
        resetConfigs()
        ServerFlags.off()
        ClientFlags.off()
        beforeTest()
    }

    /** Invoked before each test. */
    protected abstract suspend fun beforeTest()

    /** Invoked after each test. */
    protected abstract suspend fun afterTest()

    /**
     * Executes a unit test.
     *
     * @param timeout The maximum duration the test is allowed to run before failing.
     * @param block The block to execute.
     */
    protected fun runUnitTest(timeout: Duration = 60.seconds, block: suspend TestScope.(TestDispatcher) -> Unit) {
        try {
            runTest(timeout = timeout) {
                val testDispatcher = UnconfinedTestDispatcher(scheduler = testScheduler)
                val scope = backgroundScope
                try {
                    setup(dispatcher = testDispatcher)
                    block(testDispatcher)
                    testScheduler.advanceUntilIdle()
                } finally {
                    reset(scope = scope)
                }
            }
        } finally {
            resetDispatchers()
        }
    }

    /**
     * Executes a server test.
     *
     * @param timeout The maximum duration the test is allowed to run before failing.
     * @param block The block to execute.
     */
    protected fun runServerTest(timeout: Duration = 60.seconds, block: suspend ApplicationTestBuilder.(TestDispatcher) -> Unit) {
        try {
            testApplication {
                val testDispatcher = UnconfinedTestDispatcher()
                val scope = CoroutineScope(context = testDispatcher)
                try {
                    setup(dispatcher = testDispatcher)
                    withTimeout(timeout = timeout) { block(testDispatcher) }
                } finally {
                    reset(scope = scope)
                }
            }
        } finally {
            resetDispatchers()
        }
    }

    /**
     * Executes a UI test.
     *
     * @param timeout The maximum duration the test is allowed to run before failing.
     * @param block The block to execute.
     */
    protected fun runUITest(timeout: Duration = 60.seconds, block: suspend ComposeUiTest.(TestDispatcher) -> Unit) {
        try {
            runComposeUiTest(config = ComposeUiTestConfig(testTimeout = timeout)) {
                val testDispatcher = UnconfinedTestDispatcher()
                val scope = CoroutineScope(context = testDispatcher)
                try {
                    setup(dispatcher = testDispatcher)
                    block(testDispatcher)
                    waitForIdle()
                } finally {
                    reset(scope = scope)
                }
            }
        } finally {
            resetDispatchers()
        }
    }

    /**
     * Renders a Composable within the test harness, providing [compositionValues] and a lifecycle owner of its own, and waits for the UI to settle.
     *
     * @param compositionValues The composition values to provide.
     * @param content The Composable to render.
     */
    protected fun ComposeUiTest.setContent(
        compositionValues: List<ProvidedValue<*>>,
        content: @Composable () -> Unit
    ) {
        setContent {
            val providers = remember { (compositionValues + (LocalLifecycleOwner provides OverridableLifecycleOwner())).toTypedArray() }
            CompositionLocalProvider(values = providers, content = content)
        }
        waitForIdle()
    }

    /**
     * Moves [lifecycleOwner] to the background and back to the foreground, waiting for the UI to settle after each move.
     *
     * @param lifecycleOwner The lifecycle owner to move.
     */
    protected fun ComposeUiTest.pauseAndResume(lifecycleOwner: OverridableLifecycleOwner) {
        runOnUiThread { lifecycleOwner.setCurrentState(state = Lifecycle.State.STARTED) }
        waitForIdle()
        runOnUiThread { lifecycleOwner.setCurrentState(state = Lifecycle.State.RESUMED) }
        waitForIdle()
    }

    /**
     * Creates a store owned by the test, cleared at the end of the test before [afterTest]. The test ends once the work of the store has stopped.
     *
     * @param T The type of the store.
     * @param create Creates the store.
     * @return The created store.
     */
    protected inline fun <T: ViewModel> store(create: () -> T): T = create().also { own(viewModel = it) }

    /**
     * Makes the test own [viewModel], so it is cleared at the end of the test, leaving a store the test already owns as it is.
     *
     * @param viewModel The store to own.
     */
    @PublishedApi
    internal fun own(viewModel: ViewModel) {
        val job = viewModel.viewModelScope.coroutineContext.job
        if (storeJobs.any { it === job }) return
        viewModelStore.put(key = "store_${storeJobs.size}", viewModel = viewModel)
        storeJobs.add(element = job)
    }
}
