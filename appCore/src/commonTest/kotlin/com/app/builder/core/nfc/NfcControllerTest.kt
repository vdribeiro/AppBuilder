package com.app.builder.core.nfc

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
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
        /** The callback handed to the latest read or write session. */
        var onResult: ((Result) -> Unit)? = null
        /** Whether the latest read session sends its tag to [TagProvider], or null before any read. */
        var dispatch: Boolean? = null

        override val available: Boolean = true

        override fun platformRead(dispatch: Boolean, onResult: (Result) -> Unit) {
            events.add(element = "read")
            this.dispatch = dispatch
            this.onResult = onResult
        }

        override fun platformWrite(records: List<NfcRecord>, onResult: (Result) -> Unit) {
            events.add(element = "write")
            this.onResult = onResult
        }

        override fun platformStop() {
            events.add(element = "stop")
        }

        override fun platformDispose() {
            events.add(element = "dispose")
        }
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

        reader.read(dispatch = false, onResult = {})

        assertEquals(expected = listOf("stop", "read"), actual = reader.events)
        assertEquals(expected = NfcController.State.Scanning, actual = reader.state.value)
    }

    /** Verifies that stopping the session transitions the reader back to idle. */
    @Test
    fun stopTransitionsToIdle() = runUnitTest {
        val reader = RecordingNfcController()
        reader.read(dispatch = false, onResult = {})
        reader.events.clear()

        reader.stop()

        assertEquals(expected = listOf("stop"), actual = reader.events)
        assertEquals(expected = NfcController.State.Idle, actual = reader.state.value)
    }

    /** Verifies that requesting a write transitions the reader to writing. */
    @Test
    fun writeTransitionsToWriting() = runUnitTest {
        val reader = RecordingNfcController()

        reader.write(records = listOf(fillerRecord), onResult = {})

        assertEquals(expected = listOf("stop", "write"), actual = reader.events)
        assertEquals(expected = NfcController.State.Writing, actual = reader.state.value)
    }

    /** Verifies that requesting a write while scanning stops the scan first. */
    @Test
    fun writeStopsAnActiveScanBeforeWriting() = runUnitTest {
        val reader = RecordingNfcController()
        reader.read(dispatch = false, onResult = {})
        reader.events.clear()

        reader.write(records = listOf(fillerRecord), onResult = {})

        assertEquals(expected = listOf("stop", "write"), actual = reader.events)
        assertEquals(expected = NfcController.State.Writing, actual = reader.state.value)
    }

    /** Verifies that a read hands its callback to the platform session. */
    @Test
    fun readHandsTheCallbackToThePlatform() = runUnitTest {
        val reader = RecordingNfcController()
        val results = mutableListOf<NfcController.Result>()
        reader.read(dispatch = false, onResult = { results.add(element = it) })

        reader.onResult?.invoke(NfcController.Result.ReadFailed)

        assertEquals(expected = listOf<NfcController.Result>(NfcController.Result.ReadFailed), actual = results)
    }

    /** Verifies that a read hands the platform session whether the tag is sent to [TagProvider]. */
    @Test
    fun readHandsTheDispatchFlagToThePlatform() = runUnitTest {
        val reader = RecordingNfcController()

        reader.read(dispatch = true, onResult = {})
        assertEquals(expected = true, actual = reader.dispatch)

        reader.read(dispatch = false, onResult = {})
        assertEquals(expected = false, actual = reader.dispatch)
    }

    /** Verifies that a write hands its callback to the platform session. */
    @Test
    fun writeHandsTheCallbackToThePlatform() = runUnitTest {
        val reader = RecordingNfcController()
        val results = mutableListOf<NfcController.Result>()
        reader.write(records = listOf(fillerRecord), onResult = { results.add(element = it) })

        val written = NfcController.Result.Written(id = "tag", records = listOf(fillerRecord))
        reader.onResult?.invoke(written)

        assertEquals(expected = listOf<NfcController.Result>(written), actual = results)
    }

    /** Verifies that disabling the NFC feature flag forces the reader back to idle. */
    @Test
    fun disabledFlagForcesIdle() = runUnitTest {
        val reader = RecordingNfcController()
        reader.read(dispatch = false, onResult = {})
        assertEquals(expected = NfcController.State.Scanning, actual = reader.state.value)

        ClientFlags.set { it.copy(nfc = false) }
        reader.read(dispatch = false, onResult = {})

        assertEquals(expected = NfcController.State.Idle, actual = reader.state.value)
    }

    /** Verifies that disabling the NFC feature flag stops the active session. */
    @Test
    fun disabledFlagStopsTheActiveSession() = runUnitTest {
        val reader = RecordingNfcController()
        reader.read(dispatch = false, onResult = {})
        assertEquals(expected = NfcController.State.Scanning, actual = reader.state.value)

        ClientFlags.set { it.copy(nfc = false) }

        reader.state.first { it == NfcController.State.Idle }
    }

    /** Verifies that disabling the NFC feature flag makes a write request stop the session instead of writing. */
    @Test
    fun disabledFlagIgnoresWrite() = runUnitTest {
        val reader = RecordingNfcController()
        ClientFlags.set { it.copy(nfc = false) }

        reader.write(records = listOf(fillerRecord), onResult = {})

        assertEquals(expected = listOf("stop"), actual = reader.events)
        assertEquals(expected = NfcController.State.Idle, actual = reader.state.value)
    }

    /** Verifies that a controller overriding only [NfcController.available] can read and write through the default platform hooks. */
    @Test
    fun defaultPlatformHooksAllowReadAndWrite() = runUnitTest {
        val reader = object: NfcController() {
            override val available: Boolean = true
        }

        reader.read(dispatch = false, onResult = {})
        assertEquals(expected = NfcController.State.Scanning, actual = reader.state.value)

        reader.write(records = listOf(fillerRecord), onResult = {})
        assertEquals(expected = NfcController.State.Writing, actual = reader.state.value)
    }

    /** Verifies that an unavailable controller ignores read and write requests. */
    @Test
    fun unavailableControllerIgnoresActions() = runUnitTest {
        val reader = NfcController()

        reader.read(dispatch = false, onResult = {})
        reader.write(records = listOf(fillerRecord), onResult = {})

        assertEquals(expected = NfcController.State.Idle, actual = reader.state.value)
    }

    /** Verifies that disposing the controller stops the session and releases platform resources. */
    @Test
    fun disposeStopsSessionAndReleasesPlatformResources() = runUnitTest {
        val reader = RecordingNfcController()
        reader.read(dispatch = false, onResult = {})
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
        reader.read(dispatch = false, onResult = {})

        reader.dispose()

        assertEquals(expected = NfcController.State.Idle, actual = reader.state.value)
    }

    /** Verifies that an exception thrown by the platform's stop call is caught and still leaves the controller idle. */
    @Test
    fun exceptionFromPlatformStopIsCaught() = runUnitTest {
        val reader = object: NfcController() {
            override val available: Boolean = true
            override fun platformStop() {
                throw IllegalStateException("boom")
            }
        }
        reader.read(dispatch = false, onResult = {})

        reader.stop()

        assertEquals(expected = NfcController.State.Idle, actual = reader.state.value)
    }

    /** Verifies that an exception thrown by the platform's read call is caught and force-stops the session. */
    @Test
    fun exceptionFromPlatformReadForceStopsSession() = runUnitTest {
        val reader = object: NfcController() {
            override val available: Boolean = true
            override fun platformRead(dispatch: Boolean, onResult: (Result) -> Unit) {
                throw IllegalStateException("boom")
            }
        }

        reader.read(dispatch = false, onResult = {})

        assertEquals(expected = NfcController.State.Idle, actual = reader.state.value)
    }

    /** Verifies that an exception thrown by the platform's write call is caught and force-stops the session. */
    @Test
    fun exceptionFromPlatformWriteForceStopsSession() = runUnitTest {
        val reader = object: NfcController() {
            override val available: Boolean = true
            override fun platformWrite(records: List<NfcRecord>, onResult: (Result) -> Unit) {
                throw IllegalStateException("boom")
            }
        }

        reader.write(records = listOf(fillerRecord), onResult = {})

        assertEquals(expected = NfcController.State.Idle, actual = reader.state.value)
    }

    /** Verifies that the platform NFC controller handles every call without throwing. */
    @Test
    fun platformNfcControllerHandlesEveryCallWithoutThrowing() = runUnitTest {
        val reader = createNfcController()

        reader.read(dispatch = false, onResult = {})
        reader.write(records = listOf(fillerRecord), onResult = {})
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
