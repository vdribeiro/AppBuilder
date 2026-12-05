package com.app.builder.test

import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeSource
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.test.TestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withTimeout
import io.ktor.server.testing.ApplicationTestBuilder
import io.ktor.server.testing.testApplication
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.v2.runComposeUiTest
import com.app.builder.core.config.ClientConfigs
import com.app.builder.core.config.ClientFlags
import com.app.builder.core.config.ServerConfigs
import com.app.builder.core.config.ServerFlags
import com.app.builder.core.flow.Dispatcher
import com.app.builder.core.flow.io
import com.app.builder.core.locale.DateTime
import com.app.builder.core.locale.MockClock
import com.app.builder.core.telemetry.MockLogger
import com.app.builder.core.telemetry.Telemetry

/** Class for defining test cases. It provides the shared hermetic testing environment by handling feature flags, configs, telemetry, the clock and coroutine dispatchers. */
abstract class SharedTestCase {

    /** Invoked before each test. */
    protected abstract suspend fun beforeTest()

    /** Invoked after each test. */
    protected abstract suspend fun afterTest()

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
     * Executes a UI test.
     *
     * @param timeout The maximum duration the test is allowed to run before failing.
     * @param block The block to execute.
     */
    protected fun runUITest(timeout: Duration = 60.seconds, block: suspend ComposeUiTest.(TestDispatcher) -> Unit) {
        try {
            runComposeUiTest(testTimeout = timeout) {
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
}
