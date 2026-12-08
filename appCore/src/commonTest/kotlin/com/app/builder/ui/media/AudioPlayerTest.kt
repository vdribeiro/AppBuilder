package com.app.builder.ui.media

import kotlin.test.Test
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.app.builder.core.media.AudioPlayer
import com.app.builder.test.TestCase
import com.app.builder.ui.lifecycle.OverridableLifecycleOwner

class AudioPlayerTest: TestCase() {

    /** Verifies that [RegisterAudioPlayerLifecycle] does not pause playback merely from mounting. */
    @Test
    fun audioPlayerLifecycleDoesNotPauseOnStart() = runUITest {
        var audioPlayer: AudioPlayer? = null

        setUI { audioPlayer = rememberAudioPlayer() }

        assertTrue(actual = audioPlayer?.playlists?.value.orEmpty().values.none { it.state == AudioPlayer.State.Paused })
    }

    /** Verifies that [rememberAudioPlayer] provides an audio player. */
    @Test
    fun rememberAudioPlayerProvidesAPlayer() = runUITest {
        var audioPlayer: AudioPlayer? = null

        setUI { audioPlayer = rememberAudioPlayer() }

        assertNotNull(actual = audioPlayer)
    }

    /** Verifies that [rememberAudioPlayer] returns the same instance across recompositions. */
    @Test
    fun rememberAudioPlayerIsStableAcrossRecompositions() = runUITest {
        val players = mutableListOf<AudioPlayer>()

        setUI {
            val counter = remember { mutableIntStateOf(value = 0) }
            players.add(element = rememberAudioPlayer())
            LaunchedEffect(key1 = Unit) { counter.value = 1 }
        }
        waitForIdle()

        assertTrue(actual = players.isNotEmpty())
        assertTrue(actual = players.all { it === players.first() })
    }

    /** Verifies that moving the app to the background and back leaves no playlist of [rememberAudioPlayer] playing when none was. */
    @Test
    fun backgroundAndForegroundResumeNothingWhenNothingPlayed() = runUITest {
        val lifecycleOwner = OverridableLifecycleOwner()
        var audioPlayer: AudioPlayer? = null
        setUI {
            CompositionLocalProvider(LocalLifecycleOwner provides lifecycleOwner) { audioPlayer = rememberAudioPlayer() }
        }

        pauseAndResume(lifecycleOwner = lifecycleOwner)

        assertTrue(actual = assertNotNull(actual = audioPlayer).playlists.value.values.none { it.state == AudioPlayer.State.Playing })
    }
}
