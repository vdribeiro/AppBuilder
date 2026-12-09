package com.app.builder.core.media

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import com.app.builder.core.config.ClientFlags
import com.app.builder.test.TestCase

class SoundEffectsTest: TestCase() {

    override suspend fun beforeTest() {
        super.beforeTest()
        ClientFlags.set { it.copy(audio = true) }
    }

    /** A test fixture [SoundEffects] that records every invoked platform action as an event. */
    private class RecordingSoundEffects: SoundEffects() {
        /** The events recorded so far by this test fixture. */
        val events = mutableListOf<String>()

        override val available: Boolean = true

        override fun platformLoad(sound: String) {
            events.add(element = "load $sound")
        }

        override fun platformPlay(sound: String) {
            events.add(element = "play $sound")
        }

        override fun platformUnload(sound: String) {
            events.add(element = "unload $sound")
        }

        override fun platformDispose() {
            events.add(element = "dispose")
        }
    }

    /** Verifies that a loaded sound plays every time it is asked to. */
    @Test
    fun loadedSoundPlays() = runUnitTest {
        val soundEffects = RecordingSoundEffects()
        soundEffects.load(sound = "a")

        soundEffects.play(sound = "a")
        soundEffects.play(sound = "a")

        assertEquals(expected = listOf("load a", "play a", "play a"), actual = soundEffects.events)
    }

    /** Verifies that playing a sound that was never loaded is ignored. */
    @Test
    fun playWithoutLoadIsIgnored() = runUnitTest {
        val soundEffects = RecordingSoundEffects()

        soundEffects.play(sound = "a")

        assertTrue(actual = soundEffects.events.isEmpty())
    }

    /** Verifies that a sound loaded twice is decoded once and released only once both loads are undone. */
    @Test
    fun soundLoadedTwiceStaysLoadedUntilUnloadedTwice() = runUnitTest {
        val soundEffects = RecordingSoundEffects()
        soundEffects.load(sound = "a")
        soundEffects.load(sound = "a")

        soundEffects.unload(sound = "a")
        soundEffects.play(sound = "a")
        soundEffects.unload(sound = "a")
        soundEffects.play(sound = "a")

        assertEquals(expected = listOf("load a", "play a", "unload a"), actual = soundEffects.events)
    }

    /** Verifies that unloading a sound that was never loaded is ignored. */
    @Test
    fun unloadWithoutLoadIsIgnored() = runUnitTest {
        val soundEffects = RecordingSoundEffects()

        soundEffects.unload(sound = "a")

        assertTrue(actual = soundEffects.events.isEmpty())
    }

    /** Verifies that sounds are still loaded while the audio feature flag is off, but not played. */
    @Test
    fun disabledByFeatureFlagLoadsButDoesNotPlay() = runUnitTest {
        val soundEffects = RecordingSoundEffects()
        ClientFlags.set { it.copy(audio = false) }

        soundEffects.load(sound = "a")
        soundEffects.play(sound = "a")

        assertEquals(expected = listOf("load a"), actual = soundEffects.events)

        ClientFlags.set { it.copy(audio = true) }
        soundEffects.play(sound = "a")

        assertEquals(expected = listOf("load a", "play a"), actual = soundEffects.events)
    }

    /** Verifies that every action is ignored while the sound effects report themselves as unavailable. */
    @Test
    fun unavailableSoundEffectsIgnoreEveryAction() = runUnitTest {
        val events = mutableListOf<String>()
        val soundEffects = object: SoundEffects() {
            override fun platformLoad(sound: String) {
                events.add(element = "load $sound")
            }

            override fun platformPlay(sound: String) {
                events.add(element = "play $sound")
            }

            override fun platformUnload(sound: String) {
                events.add(element = "unload $sound")
            }
        }

        soundEffects.load(sound = "a")
        soundEffects.play(sound = "a")
        soundEffects.unload(sound = "a")

        assertTrue(actual = events.isEmpty())
    }

    /** Verifies that disposing releases platform resources and leaves no sound loaded. */
    @Test
    fun disposeReleasesPlatformResourcesAndUnloadsEverySound() = runUnitTest {
        val soundEffects = RecordingSoundEffects()
        soundEffects.load(sound = "a")
        soundEffects.events.clear()

        soundEffects.dispose()
        soundEffects.play(sound = "a")
        soundEffects.unload(sound = "a")

        assertEquals(expected = listOf("dispose"), actual = soundEffects.events)
    }

    /** Verifies that sound effects overriding only [SoundEffects.available] can load, play and unload through the default platform hooks. */
    @Test
    fun defaultPlatformHooksAllowLoadPlayAndUnload() = runUnitTest {
        val soundEffects = object: SoundEffects() {
            override val available: Boolean = true
        }

        soundEffects.load(sound = "a")
        soundEffects.play(sound = "a")
        soundEffects.unload(sound = "a")
        soundEffects.dispose()
    }

    /** Verifies that an exception thrown by the platform's load call is caught. */
    @Test
    fun exceptionFromPlatformLoadIsCaught() = runUnitTest {
        val soundEffects = object: SoundEffects() {
            override val available: Boolean = true
            override fun platformLoad(sound: String) {
                throw IllegalStateException("boom")
            }
        }

        soundEffects.load(sound = "a")
    }

    /** Verifies that an exception thrown by the platform's play call is caught. */
    @Test
    fun exceptionFromPlatformPlayIsCaught() = runUnitTest {
        val soundEffects = object: SoundEffects() {
            override val available: Boolean = true
            override fun platformPlay(sound: String) {
                throw IllegalStateException("boom")
            }
        }
        soundEffects.load(sound = "a")

        soundEffects.play(sound = "a")
    }

    /** Verifies that an exception thrown by the platform's unload call is caught. */
    @Test
    fun exceptionFromPlatformUnloadIsCaught() = runUnitTest {
        val soundEffects = object: SoundEffects() {
            override val available: Boolean = true
            override fun platformUnload(sound: String) {
                throw IllegalStateException("boom")
            }
        }
        soundEffects.load(sound = "a")

        soundEffects.unload(sound = "a")
    }

    /** Verifies that an exception thrown by the platform's dispose call is caught. */
    @Test
    fun exceptionFromPlatformDisposeIsCaught() = runUnitTest {
        val soundEffects = object: SoundEffects() {
            override val available: Boolean = true
            override fun platformDispose() {
                throw IllegalStateException("boom")
            }
        }

        soundEffects.dispose()
    }

    /** Verifies that [SoundEffects.create] produces an instance without throwing. */
    @Test
    fun createProducesSoundEffects() = runUnitTest {
        assertNotNull(actual = SoundEffects.create())
    }
}
