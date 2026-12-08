package com.app.builder.ui.media

import kotlin.test.Test
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import com.app.builder.core.media.SoundEffects
import com.app.builder.test.TestCase

class SoundEffectsTest: TestCase() {

    /** Verifies that [rememberSoundEffects] provides a [SoundEffects]. */
    @Test
    fun rememberSoundEffectsProvidesSoundEffects() = runUITest {
        var soundEffects: SoundEffects? = null

        setUI { soundEffects = rememberSoundEffects() }

        assertNotNull(actual = soundEffects)
    }

    /** Verifies that [rememberSoundEffects] returns the same instance across recompositions. */
    @Test
    fun rememberSoundEffectsIsStableAcrossRecompositions() = runUITest {
        val instances = mutableListOf<SoundEffects>()

        setUI {
            val counter = remember { mutableIntStateOf(value = 0) }
            instances.add(element = rememberSoundEffects())
            LaunchedEffect(key1 = Unit) { counter.value = 1 }
        }
        waitForIdle()

        assertTrue(actual = instances.isNotEmpty())
        assertTrue(actual = instances.all { it === instances.first() })
    }
}
