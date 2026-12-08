package com.app.builder.ui.media

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.app.builder.core.config.ClientFlags
import com.app.builder.core.media.MusicPlayer
import com.app.builder.test.TestCase
import com.app.builder.ui.lifecycle.OverridableLifecycleOwner

class MusicPlayerTest: TestCase() {

    /** Verifies that [RegisterMusicPlayerLifecycle] does not pause playback merely from mounting. */
    @Test
    fun musicPlayerLifecycleDoesNotPauseOnStart() = runUITest {
        var musicPlayer: MusicPlayer? = null

        setUI { musicPlayer = rememberMusicPlayer() }

        assertTrue(actual = musicPlayer?.playlists?.value.orEmpty().values.none { it.state == MusicPlayer.State.Paused })
    }

    /** Verifies that [rememberMusicPlayer] provides a music player. */
    @Test
    fun rememberMusicPlayerProvidesAPlayer() = runUITest {
        var musicPlayer: MusicPlayer? = null

        setUI { musicPlayer = rememberMusicPlayer() }

        assertNotNull(actual = musicPlayer)
    }

    /** Verifies that [rememberMusicPlayer] returns the same instance across recompositions. */
    @Test
    fun rememberMusicPlayerIsStableAcrossRecompositions() = runUITest {
        val players = mutableListOf<MusicPlayer>()

        setUI {
            val counter = remember { mutableIntStateOf(value = 0) }
            players.add(element = rememberMusicPlayer())
            LaunchedEffect(key1 = Unit) { counter.value = 1 }
        }
        waitForIdle()

        assertTrue(actual = players.isNotEmpty())
        assertTrue(actual = players.all { it === players.first() })
    }

    /** Verifies that moving the app to the background and back leaves no playlist of [rememberMusicPlayer] playing when none was. */
    @Test
    fun backgroundAndForegroundResumeNothingWhenNothingPlayed() = runUITest {
        val lifecycleOwner = OverridableLifecycleOwner()
        var musicPlayer: MusicPlayer? = null
        setUI {
            CompositionLocalProvider(LocalLifecycleOwner provides lifecycleOwner) { musicPlayer = rememberMusicPlayer() }
        }

        pauseAndResume(lifecycleOwner = lifecycleOwner)

        assertTrue(actual = assertNotNull(actual = musicPlayer).playlists.value.values.none { it.state == MusicPlayer.State.Playing })
    }

    /** Verifies that [LoopingTrack] keeps its track set while in the composition, plays it while playing, stops it otherwise and removes it when leaving. */
    @Test
    fun loopingTrackFollowsPlaying() = runUITest {
        ClientFlags.set { it.copy(audio = true) }
        val musicPlayer = object: MusicPlayer() {
            override val available: Boolean = true
        }
        var playing by mutableStateOf(value = false)
        var shown by mutableStateOf(value = true)

        setUI { if (shown) LoopingTrack(musicPlayer = musicPlayer, key = "music", track = "a", playing = playing) }
        waitForIdle()
        assertEquals(expected = listOf("a"), actual = musicPlayer.playlists.value["music"]?.tracks)
        assertEquals(expected = MusicPlayer.State.Idle, actual = musicPlayer.playlists.value["music"]?.state)

        playing = true
        waitForIdle()
        assertEquals(expected = MusicPlayer.State.Playing, actual = musicPlayer.playlists.value["music"]?.state)

        playing = false
        waitForIdle()
        assertEquals(expected = MusicPlayer.State.Idle, actual = musicPlayer.playlists.value["music"]?.state)

        shown = false
        waitForIdle()
        assertNull(actual = musicPlayer.playlists.value["music"])
    }
}
