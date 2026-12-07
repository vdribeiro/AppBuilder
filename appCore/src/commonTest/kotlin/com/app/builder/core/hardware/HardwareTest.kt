package com.app.builder.core.hardware

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.coroutines.flow.first
import com.app.builder.core.config.ClientFlags
import com.app.builder.test.TestCase

class HardwareTest: TestCase() {

    /** Verifies that each hardware is enabled by its own client feature flag alone. */
    @Test
    fun enabledFollowsTheHardwareFlag() = runUnitTest {
        val off = ClientFlags.off()
        assertTrue(actual = Hardware.entries.none { it.enabled })

        ClientFlags.set { off.copy(nfc = true) }
        assertEquals(expected = listOf(Hardware.NFC), actual = Hardware.entries.filter { it.enabled })

        ClientFlags.set { off.copy(camera = true) }
        assertEquals(expected = listOf(Hardware.CAMERA), actual = Hardware.entries.filter { it.enabled })

        ClientFlags.set { off.copy(music = true) }
        assertEquals(expected = listOf(Hardware.AUDIO), actual = Hardware.entries.filter { it.enabled })

        ClientFlags.set { off.copy(locationCapture = true) }
        assertEquals(expected = listOf(Hardware.LOCATION), actual = Hardware.entries.filter { it.enabled })
    }

    /** Verifies that a hardware is enabled only while its client feature flag is on and the user has not switched it off. */
    @Test
    fun enabledNeedsTheFlagAndTheSwitch() = runUnitTest {
        ClientFlags.off()
        assertFalse(actual = Hardware.NFC.enabled)

        ClientFlags.set { it.copy(nfc = true, camera = true) }
        assertTrue(actual = Hardware.NFC.enabled)
        assertTrue(actual = Hardware.CAMERA.enabled)

        DisabledHardware.set { it + Hardware.NFC }
        assertFalse(actual = Hardware.NFC.enabled)
        assertTrue(actual = Hardware.CAMERA.enabled)

        DisabledHardware.reset()
        assertTrue(actual = Hardware.NFC.enabled)
    }

    /** Verifies that observing a hardware emits its enabled value as the flag and the switch change. */
    @Test
    fun enabledFlowFollowsTheFlagAndTheSwitch() = runUnitTest {
        ClientFlags.off()
        assertFalse(actual = Hardware.LOCATION.enabledFlow.first())

        ClientFlags.set { it.copy(locationCapture = true) }
        assertTrue(actual = Hardware.LOCATION.enabledFlow.first())

        DisabledHardware.set { it + Hardware.LOCATION }
        assertFalse(actual = Hardware.LOCATION.enabledFlow.first())
    }
}
