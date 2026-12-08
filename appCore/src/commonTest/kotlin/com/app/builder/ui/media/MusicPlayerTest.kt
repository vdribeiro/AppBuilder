package com.app.builder.ui.media

import kotlin.test.Test
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.lifecycle.compose.LocalLifecycleOwner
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
}
