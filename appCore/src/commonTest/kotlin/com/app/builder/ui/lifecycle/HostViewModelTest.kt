package com.app.builder.ui.lifecycle

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotSame
import kotlin.test.assertSame
import kotlin.test.assertTrue
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import com.app.builder.test.TestCase

class HostViewModelTest: TestCase() {

    /** A [ViewModel] fixture that records whether it was cleared. */
    private class RecordingViewModel: ViewModel() {
        /** Whether [onCleared] ran. */
        var cleared = false

        override fun onCleared() {
            cleared = true
        }
    }

    /** Verifies that [hostViewModel] gives every caller in the host the same store for a key and a separate store for another key. */
    @Test
    fun hostViewModelSharesTheStoreOfAKey() = runUITest {
        val first = mutableListOf<RecordingViewModel>()
        val other = mutableListOf<RecordingViewModel>()

        setUI {
            HostViewModelStoreOwner(key = Unit) {
                first.add(element = hostViewModel(key = "first") { RecordingViewModel() })
                first.add(element = hostViewModel(key = "first") { RecordingViewModel() })
                other.add(element = hostViewModel(key = "other") { RecordingViewModel() })
            }
        }

        assertSame(expected = first[0], actual = first[1])
        assertNotSame(illegal = first[0], actual = other[0])
    }

    /** Verifies that [HostViewModelStoreOwner] clears its stores when it leaves the composition. */
    @Test
    fun leavingTheCompositionClearsTheStores() = runUITest {
        var show by mutableStateOf(value = true)
        var viewModel: RecordingViewModel? = null

        setUI {
            if (show) HostViewModelStoreOwner(key = Unit) {
                viewModel = hostViewModel(key = "store") { RecordingViewModel() }
            }
        }
        assertFalse(actual = viewModel?.cleared ?: true)

        show = false
        waitForIdle()

        assertTrue(actual = viewModel?.cleared ?: false)
    }

    /** Verifies that changing the key of [HostViewModelStoreOwner] clears the stores and creates them anew. */
    @Test
    fun changingTheKeyRecreatesTheStores() = runUITest {
        var key by mutableStateOf(value = 1)
        val viewModels = mutableListOf<RecordingViewModel>()

        setUI {
            HostViewModelStoreOwner(key = key) {
                val viewModel = hostViewModel(key = "store") { RecordingViewModel() }
                if (viewModels.lastOrNull() !== viewModel) viewModels.add(element = viewModel)
            }
        }

        key = 2
        waitForIdle()

        assertEquals(expected = 2, actual = viewModels.size)
        assertTrue(actual = viewModels[0].cleared)
        assertFalse(actual = viewModels[1].cleared)
    }

    /** Verifies that reading [LocalHostViewModelStoreOwner] outside a [HostViewModelStoreOwner] fails. */
    @Test
    fun readingTheOwnerOutsideAHostFails() = runUITest {
        assertFailsWith<IllegalStateException> {
            setUI { LocalHostViewModelStoreOwner.current }
        }
    }
}
