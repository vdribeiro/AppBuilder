package com.app.builder.ui.nfc

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertSame
import androidx.compose.runtime.CompositionLocalProvider
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.app.builder.core.nfc.NfcController
import com.app.builder.test.TestCase
import com.app.builder.ui.lifecycle.OverridableLifecycleOwner

class NfcControllerTest: TestCase() {

    /** Verifies that [rememberNfcController] provides a non-null [NfcController]. */
    @Test
    fun nfcReader() = runUITest {
        var reader: NfcController? = null
        setUI {
            reader = rememberNfcController()
        }
        assertNotNull(actual = reader)
    }

    /** Verifies that [rememberNfcController] provides the shared [NfcController.instance]. */
    @Test
    fun rememberNfcControllerUsesTheSharedInstance() = runUITest {
        var reader: NfcController? = null

        setUI { reader = rememberNfcController() }

        assertSame(expected = NfcController.instance, actual = reader)
    }

    /** Verifies that moving the app to the background and back leaves the controller of [rememberNfcController] idle. */
    @Test
    fun backgroundAndForegroundKeepTheControllerIdle() = runUITest {
        val lifecycleOwner = OverridableLifecycleOwner()
        var reader: NfcController? = null
        setUI {
            CompositionLocalProvider(LocalLifecycleOwner provides lifecycleOwner) { reader = rememberNfcController() }
        }

        pauseAndResume(lifecycleOwner = lifecycleOwner)

        assertEquals(expected = NfcController.State.Idle, actual = reader?.state?.value)
    }
}
