package com.app.builder.core.nfc

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.first
import com.app.builder.core.config.ClientFlags
import com.app.builder.domain.EntityType
import com.app.builder.test.TestCase

class NfcControllerTest: TestCase() {

    override suspend fun beforeTest() {
        super.beforeTest()
        ClientFlags.set { it.copy(nfc = true) }
    }

    /** A filler [NfcRecord] used only to exercise the write path; its content is irrelevant to these tests. */
    private val fillerRecord = NfcRecord.Open(entityType = EntityType.TASK)

    /** A test fixture [NfcController] that records every invoked action as an event. */
    private class RecordingNfcController: NfcController() {
        /** The events recorded so far by this test fixture. */
        val events = mutableListOf<String>()

        override val available: Boolean = true

        override fun platformRead() {
            events.add(element = "read")
        }

        override fun platformWrite(records: List<NfcRecord>) {
            events.add(element = "write")
        }

        override fun platformStop() {
            events.add(element = "stop")
        }

        override fun platformDispose() {
            events.add(element = "dispose")
        }

        /**
         * Reports [result] as a platform session would.
         *
         * @param result The outcome to report.
         */
        fun finish(result: Result) = report(result = result)
    }

    /** Verifies that a new [NfcController] starts in the idle state. */
    @Test
    fun initialStateIsIdle() = runUnitTest {
        val reader = RecordingNfcController()
        assertEquals(expected = NfcController.State.Idle, actual = reader.state.value)
    }

    /** Verifies that starting a read transitions the reader to scanning. */
    @Test
    fun readTransitionsToScanning() = runUnitTest {
        val reader = RecordingNfcController()

        reader.read()

        assertEquals(expected = listOf("stop", "read"), actual = reader.events)
        assertEquals(expected = NfcController.State.Scanning, actual = reader.state.value)
    }

    /** Verifies that stopping the session transitions the reader back to idle. */
    @Test
    fun stopTransitionsToIdle() = runUnitTest {
        val reader = RecordingNfcController()
        reader.read()
        reader.events.clear()

        reader.stop()

        assertEquals(expected = listOf("stop"), actual = reader.events)
        assertEquals(expected = NfcController.State.Idle, actual = reader.state.value)
    }

    /** Verifies that requesting a write transitions the reader to writing. */
    @Test
    fun writeTransitionsToWriting() = runUnitTest {
        val reader = RecordingNfcController()

        reader.write(records = listOf(fillerRecord))

        assertEquals(expected = listOf("stop", "write"), actual = reader.events)
        assertEquals(expected = NfcController.State.Writing, actual = reader.state.value)
    }

    /** Verifies that requesting a write while scanning stops the scan first. */
    @Test
    fun writeStopsAnActiveScanBeforeWriting() = runUnitTest {
        val reader = RecordingNfcController()
        reader.read()
        reader.events.clear()

        reader.write(records = listOf(fillerRecord))

        assertEquals(expected = listOf("stop", "write"), actual = reader.events)
        assertEquals(expected = NfcController.State.Writing, actual = reader.state.value)
    }

    /** Verifies that a reported outcome reaches a collector of the results. */
    @Test
    fun reportedResultReachesTheCollector() = runUnitTest {
        val reader = RecordingNfcController()
        val result = async(start = CoroutineStart.UNDISPATCHED) { reader.results.first() }

        reader.finish(result = NfcController.Result.Written)

        assertEquals(expected = NfcController.Result.Written, actual = result.await())
    }

    /** Verifies that an outcome reported while nothing collects the results is dropped. */
    @Test
    fun reportedResultWithoutCollectorIsDropped() = runUnitTest {
        val reader = RecordingNfcController()
        reader.finish(result = NfcController.Result.WriteFailed)
        val result = async(start = CoroutineStart.UNDISPATCHED) { reader.results.first() }

        reader.finish(result = NfcController.Result.ReadFailed)

        assertEquals(expected = NfcController.Result.ReadFailed, actual = result.await())
    }

    /** Verifies that disabling the NFC feature flag forces the reader back to idle. */
    @Test
    fun disabledFlagForcesIdle() = runUnitTest {
        val reader = RecordingNfcController()
        reader.read()
        assertEquals(expected = NfcController.State.Scanning, actual = reader.state.value)

        ClientFlags.set { it.copy(nfc = false) }
        reader.read()

        assertEquals(expected = NfcController.State.Idle, actual = reader.state.value)
    }

    /** Verifies that disabling the NFC feature flag stops the active session. */
    @Test
    fun disabledFlagStopsTheActiveSession() = runUnitTest {
        val reader = RecordingNfcController()
        reader.read()
        assertEquals(expected = NfcController.State.Scanning, actual = reader.state.value)

        ClientFlags.set { it.copy(nfc = false) }

        reader.state.first { it == NfcController.State.Idle }
    }

    /** Verifies that disabling the NFC feature flag makes a write request stop the session instead of writing. */
    @Test
    fun disabledFlagIgnoresWrite() = runUnitTest {
        val reader = RecordingNfcController()
        ClientFlags.set { it.copy(nfc = false) }

        reader.write(records = listOf(fillerRecord))

        assertEquals(expected = listOf("stop"), actual = reader.events)
        assertEquals(expected = NfcController.State.Idle, actual = reader.state.value)
    }

    /** Verifies that a controller overriding only [NfcController.available] can read and write through the default platform hooks. */
    @Test
    fun defaultPlatformHooksAllowReadAndWrite() = runUnitTest {
        val reader = object: NfcController() {
            override val available: Boolean = true
        }

        reader.read()
        assertEquals(expected = NfcController.State.Scanning, actual = reader.state.value)

        reader.write(records = listOf(fillerRecord))
        assertEquals(expected = NfcController.State.Writing, actual = reader.state.value)
    }

    /** Verifies that an unavailable controller ignores read and write requests. */
    @Test
    fun unavailableControllerIgnoresActions() = runUnitTest {
        val reader = NfcController()

        reader.read()
        reader.write(records = listOf(fillerRecord))

        assertEquals(expected = NfcController.State.Idle, actual = reader.state.value)
    }

    /** Verifies that disposing the controller stops the session and releases platform resources. */
    @Test
    fun disposeStopsSessionAndReleasesPlatformResources() = runUnitTest {
        val reader = RecordingNfcController()
        reader.read()
        reader.events.clear()

        reader.dispose()

        assertEquals(expected = listOf("stop", "dispose"), actual = reader.events)
        assertEquals(expected = NfcController.State.Idle, actual = reader.state.value)
    }

    /** Verifies that an exception thrown by the platform's dispose call is caught after the session has been stopped. */
    @Test
    fun exceptionFromPlatformDisposeIsCaught() = runUnitTest {
        val reader = object: NfcController() {
            override val available: Boolean = true
            override fun platformDispose() {
                throw IllegalStateException("boom")
            }
        }
        reader.read()

        reader.dispose()

        assertEquals(expected = NfcController.State.Idle, actual = reader.state.value)
    }

    /** Verifies that an exception thrown by the platform's read call is caught and force-stops the session. */
    @Test
    fun exceptionFromPlatformReadForceStopsSession() = runUnitTest {
        val reader = object: NfcController() {
            override val available: Boolean = true
            override fun platformRead() {
                throw IllegalStateException("boom")
            }
        }

        reader.read()

        assertEquals(expected = NfcController.State.Idle, actual = reader.state.value)
    }

    /** Verifies that an exception thrown by the platform's write call is caught and force-stops the session. */
    @Test
    fun exceptionFromPlatformWriteForceStopsSession() = runUnitTest {
        val reader = object: NfcController() {
            override val available: Boolean = true
            override fun platformWrite(records: List<NfcRecord>) {
                throw IllegalStateException("boom")
            }
        }

        reader.write(records = listOf(fillerRecord))

        assertEquals(expected = NfcController.State.Idle, actual = reader.state.value)
    }

    /** Verifies that the platform NFC controller handles every call without throwing. */
    @Test
    fun platformNfcControllerHandlesEveryCallWithoutThrowing() = runUnitTest {
        val reader = createNfcController()

        reader.read()
        reader.write(records = listOf(fillerRecord))
        reader.stop()
        reader.dispose()
    }

    /** Verifies that [NfcController.create] produces a usable controller instance. */
    @Test
    fun createProducesAUsableController() = runUnitTest {
        val reader = NfcController.create()

        assertNotNull(actual = reader)
        assertEquals(expected = NfcController.State.Idle, actual = reader.state.value)
    }
}
