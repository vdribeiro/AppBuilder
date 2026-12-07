package com.app.builder.core.media

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import com.app.builder.core.config.ClientFlags
import com.app.builder.test.TestCase

class AudioPlayerTest: TestCase() {

    override suspend fun beforeTest() {
        super.beforeTest()
        ClientFlags.set { it.copy(music = true) }
    }

    /** A test fixture [AudioPlayer] that records every invoked action as an event. */
    private class RecordingAudioPlayer: AudioPlayer() {
        /** The events recorded so far by this test fixture. */
        val events = mutableListOf<String>()
        /** The tracks and loop setting received by the last [platformPlay]. */
        var played: Pair<List<String>, Boolean>? = null

        override val available: Boolean = true

        override fun platformSetPlaylist(key: String, tracks: List<String>?) {
            events.add(element = "setPlaylist $key")
        }

        override fun platformPlay(key: String, tracks: List<String>, loop: Boolean) {
            events.add(element = "play $key")
            played = tracks to loop
        }

        override fun platformResume(key: String) {
            events.add(element = "resume $key")
        }

        override fun platformPause(key: String) {
            events.add(element = "pause $key")
        }

        override fun platformStop(key: String) {
            events.add(element = "stop $key")
        }

        override fun platformDispose() {
            events.add(element = "dispose")
        }

        /**
         * Exposes the protected [isPlaying] for assertions.
         *
         * @param key The key of the playlist.
         * @return `true` if the playlist is playing, `false` otherwise.
         */
        fun callIsPlaying(key: String): Boolean = isPlaying(key = key)

        /**
         * Exposes the protected [onPlaylistEnded] for assertions.
         *
         * @param key The key of the playlist.
         */
        fun callOnPlaylistEnded(key: String) = onPlaylistEnded(key = key)
    }

    /**
     * Reads the state of the playlist of a key.
     *
     * @param key The key of the playlist.
     * @return The state, or `null` when the key has no playlist.
     */
    private fun AudioPlayer.stateOf(key: String): AudioPlayer.State? = playlists.value[key]?.state

    /** Verifies that setting a playlist then playing produces the expected event sequence and state transitions. */
    @Test
    fun setPlaylistAndPlayTransitionsToPlaying() = runUnitTest {
        val audioPlayer = RecordingAudioPlayer()
        assertTrue(actual = audioPlayer.playlists.value.isEmpty())

        audioPlayer.setPlaylist(key = "music", playlist = listOf("a", "b"))
        assertEquals(expected = AudioPlayer.Playlist(tracks = listOf("a", "b")), actual = audioPlayer.playlists.value["music"])

        audioPlayer.play(key = "music", loop = true)

        assertEquals(expected = listOf("setPlaylist music", "play music"), actual = audioPlayer.events)
        assertEquals(expected = listOf("a", "b") to true, actual = audioPlayer.played)
        assertEquals(expected = AudioPlayer.State.Playing, actual = audioPlayer.stateOf(key = "music"))
    }

    /** Verifies that each key keeps its own playlist and state. */
    @Test
    fun playlistsPlayIndependently() = runUnitTest {
        val audioPlayer = RecordingAudioPlayer()
        audioPlayer.setPlaylist(key = "music", playlist = listOf("a"))
        audioPlayer.setPlaylist(key = "effect", playlist = listOf("b"))

        audioPlayer.play(key = "music")
        audioPlayer.play(key = "effect")
        audioPlayer.pause(key = "music")

        assertEquals(expected = AudioPlayer.State.Paused, actual = audioPlayer.stateOf(key = "music"))
        assertEquals(expected = AudioPlayer.State.Playing, actual = audioPlayer.stateOf(key = "effect"))
    }

    /** Verifies that setting a `null` playlist removes the playlist of the key and releases it on the platform. */
    @Test
    fun setNullPlaylistRemovesIt() = runUnitTest {
        val audioPlayer = RecordingAudioPlayer()
        audioPlayer.setPlaylist(key = "music", playlist = listOf("a"))
        audioPlayer.events.clear()

        audioPlayer.setPlaylist(key = "music", playlist = null)

        assertEquals(expected = listOf("setPlaylist music"), actual = audioPlayer.events)
        assertNull(actual = audioPlayer.playlists.value["music"])
    }

    /** Verifies that setting a playlist on a key that is playing replaces it and leaves it idle. */
    @Test
    fun setPlaylistReplacesThePlayingOne() = runUnitTest {
        val audioPlayer = RecordingAudioPlayer()
        audioPlayer.setPlaylist(key = "music", playlist = listOf("a"))
        audioPlayer.play(key = "music")

        audioPlayer.setPlaylist(key = "music", playlist = listOf("b"))

        assertEquals(expected = AudioPlayer.Playlist(tracks = listOf("b")), actual = audioPlayer.playlists.value["music"])
    }

    /** Verifies that playing a key without a playlist, or with an empty one, is ignored. */
    @Test
    fun playWithoutTracksIsIgnored() = runUnitTest {
        val audioPlayer = RecordingAudioPlayer()
        audioPlayer.setPlaylist(key = "empty", playlist = emptyList())
        audioPlayer.events.clear()

        audioPlayer.play(key = "missing")
        audioPlayer.play(key = "empty")

        assertTrue(actual = audioPlayer.events.isEmpty())
        assertEquals(expected = AudioPlayer.State.Idle, actual = audioPlayer.stateOf(key = "empty"))
    }

    /** Verifies that pausing while playing transitions to paused. */
    @Test
    fun pauseTransitionsToPaused() = runUnitTest {
        val audioPlayer = RecordingAudioPlayer()
        audioPlayer.setPlaylist(key = "music", playlist = listOf("a", "b"))
        audioPlayer.play(key = "music")
        audioPlayer.events.clear()

        audioPlayer.pause(key = "music")

        assertEquals(expected = listOf("pause music"), actual = audioPlayer.events)
        assertEquals(expected = AudioPlayer.State.Paused, actual = audioPlayer.stateOf(key = "music"))
    }

    /** Verifies that pausing a playlist that is not playing is ignored. */
    @Test
    fun pauseWhileIdleIsIgnored() = runUnitTest {
        val audioPlayer = RecordingAudioPlayer()
        audioPlayer.setPlaylist(key = "music", playlist = listOf("a"))
        audioPlayer.events.clear()

        audioPlayer.pause(key = "music")

        assertTrue(actual = audioPlayer.events.isEmpty())
        assertEquals(expected = AudioPlayer.State.Idle, actual = audioPlayer.stateOf(key = "music"))
    }

    /** Verifies that playing again while paused resumes playback. */
    @Test
    fun playResumesFromPaused() = runUnitTest {
        val audioPlayer = RecordingAudioPlayer()
        audioPlayer.setPlaylist(key = "music", playlist = listOf("a"))
        audioPlayer.play(key = "music")
        audioPlayer.pause(key = "music")
        audioPlayer.events.clear()

        audioPlayer.play(key = "music")

        assertEquals(expected = listOf("resume music"), actual = audioPlayer.events)
        assertEquals(expected = AudioPlayer.State.Playing, actual = audioPlayer.stateOf(key = "music"))
    }

    /** Verifies that playing while already playing starts the playlist again from the beginning. */
    @Test
    fun playWhileAlreadyPlayingRestarts() = runUnitTest {
        val audioPlayer = RecordingAudioPlayer()
        audioPlayer.setPlaylist(key = "effect", playlist = listOf("a"))
        audioPlayer.play(key = "effect")
        audioPlayer.events.clear()

        audioPlayer.play(key = "effect")

        assertEquals(expected = listOf("play effect"), actual = audioPlayer.events)
        assertEquals(expected = AudioPlayer.State.Playing, actual = audioPlayer.stateOf(key = "effect"))
    }

    /** Verifies that shuffling keeps every resource of the playlist and leaves the set playlist in its order. */
    @Test
    fun playShufflesThePlaybackOrderOnly() = runUnitTest {
        val audioPlayer = RecordingAudioPlayer()
        val playlist = listOf("a", "b", "c", "d")
        audioPlayer.setPlaylist(key = "music", playlist = playlist)

        audioPlayer.play(key = "music", shuffle = true)

        assertEquals(expected = playlist, actual = audioPlayer.played?.first?.sorted())
        assertEquals(expected = false, actual = audioPlayer.played?.second)
        assertEquals(expected = playlist, actual = audioPlayer.playlists.value["music"]?.tracks)
    }

    /** Verifies that stopping a playlist transitions it back to idle and keeps it set. */
    @Test
    fun stopTransitionsToIdle() = runUnitTest {
        val audioPlayer = RecordingAudioPlayer()
        audioPlayer.setPlaylist(key = "music", playlist = listOf("a"))
        audioPlayer.play(key = "music")
        audioPlayer.events.clear()

        audioPlayer.stop(key = "music")

        assertEquals(expected = listOf("stop music"), actual = audioPlayer.events)
        assertEquals(expected = AudioPlayer.State.Idle, actual = audioPlayer.stateOf(key = "music"))
    }

    /** Verifies that stopping a key without a playlist is ignored. */
    @Test
    fun stopWithoutPlaylistIsIgnored() = runUnitTest {
        val audioPlayer = RecordingAudioPlayer()

        audioPlayer.stop(key = "missing")

        assertTrue(actual = audioPlayer.events.isEmpty())
    }

    /** Verifies that stopping without a key stops every playlist. */
    @Test
    fun stopStopsEveryPlaylist() = runUnitTest {
        val audioPlayer = RecordingAudioPlayer()
        audioPlayer.setPlaylist(key = "music", playlist = listOf("a"))
        audioPlayer.setPlaylist(key = "effect", playlist = listOf("b"))
        audioPlayer.play(key = "music")
        audioPlayer.play(key = "effect")
        audioPlayer.events.clear()

        audioPlayer.stop()

        assertEquals(expected = listOf("stop music", "stop effect"), actual = audioPlayer.events)
        assertTrue(actual = audioPlayer.playlists.value.values.all { it.state == AudioPlayer.State.Idle })
    }

    /** Verifies that a playlist reaching its end transitions back to idle. */
    @Test
    fun endedPlaylistTransitionsToIdle() = runUnitTest {
        val audioPlayer = RecordingAudioPlayer()
        audioPlayer.setPlaylist(key = "effect", playlist = listOf("a"))
        audioPlayer.play(key = "effect")

        audioPlayer.callOnPlaylistEnded(key = "effect")

        assertEquals(expected = AudioPlayer.State.Idle, actual = audioPlayer.stateOf(key = "effect"))
    }

    /** Verifies that disabling the music feature flag stops playback immediately, and that playing while it is off stops instead. */
    @Test
    fun disabledByFeatureFlagStopsImmediately() = runUnitTest {
        val audioPlayer = RecordingAudioPlayer()
        audioPlayer.setPlaylist(key = "music", playlist = listOf("a"))
        audioPlayer.play(key = "music")
        audioPlayer.events.clear()

        ClientFlags.set { it.copy(music = false) }

        assertEquals(expected = listOf("stop music"), actual = audioPlayer.events)
        assertEquals(expected = AudioPlayer.State.Idle, actual = audioPlayer.stateOf(key = "music"))

        audioPlayer.play(key = "music")

        assertEquals(expected = listOf("stop music", "stop music"), actual = audioPlayer.events)
        assertEquals(expected = AudioPlayer.State.Idle, actual = audioPlayer.stateOf(key = "music"))
    }

    /** Verifies that disabling the music feature flag makes pausing stop playback instead. */
    @Test
    fun disabledByFeatureFlagStopsOnPause() = runUnitTest {
        val audioPlayer = RecordingAudioPlayer()
        audioPlayer.setPlaylist(key = "music", playlist = listOf("a"))
        ClientFlags.set { it.copy(music = false) }
        audioPlayer.events.clear()

        audioPlayer.pause(key = "music")

        assertEquals(expected = listOf("stop music"), actual = audioPlayer.events)
        assertEquals(expected = AudioPlayer.State.Idle, actual = audioPlayer.stateOf(key = "music"))
    }

    /** Verifies that playback actions are ignored while the player reports itself as unavailable. */
    @Test
    fun unavailablePlayerIgnoresPlaybackActions() = runUnitTest {
        val audioPlayer = AudioPlayer()

        audioPlayer.setPlaylist(key = "music", playlist = listOf("a"))
        audioPlayer.play(key = "music")
        audioPlayer.pause(key = "music")

        assertEquals(expected = AudioPlayer.State.Idle, actual = audioPlayer.stateOf(key = "music"))
    }

    /** Verifies that [AudioPlayer.isPlaying] defaults to false. */
    @Test
    fun isPlayingDefaultsToFalse() = runUnitTest {
        val audioPlayer = RecordingAudioPlayer()

        assertFalse(actual = audioPlayer.callIsPlaying(key = "music"))
    }

    /** Verifies that disposing the player stops playback, removes the playlists and releases platform resources. */
    @Test
    fun disposeStopsPlaybackAndReleasesPlatformResources() = runUnitTest {
        val audioPlayer = RecordingAudioPlayer()
        audioPlayer.setPlaylist(key = "music", playlist = listOf("a"))
        audioPlayer.play(key = "music")
        audioPlayer.events.clear()

        audioPlayer.dispose()

        assertEquals(expected = listOf("stop music", "dispose"), actual = audioPlayer.events)
        assertTrue(actual = audioPlayer.playlists.value.isEmpty())
    }

    /** Verifies that a player overriding only [AudioPlayer.available] can play, pause and resume through the default platform hooks. */
    @Test
    fun defaultPlatformHooksAllowPlayPauseAndResume() = runUnitTest {
        val audioPlayer = object: AudioPlayer() {
            override val available: Boolean = true
        }
        audioPlayer.setPlaylist(key = "music", playlist = listOf("a"))
        audioPlayer.play(key = "music")

        audioPlayer.pause(key = "music")
        assertEquals(expected = AudioPlayer.State.Paused, actual = audioPlayer.stateOf(key = "music"))

        audioPlayer.play(key = "music")
        assertEquals(expected = AudioPlayer.State.Playing, actual = audioPlayer.stateOf(key = "music"))
    }

    /** Verifies that an exception thrown by the platform's play call is caught and force-stops playback. */
    @Test
    fun exceptionFromPlatformPlayForceStopsPlayback() = runUnitTest {
        val audioPlayer = object: AudioPlayer() {
            override val available: Boolean = true
            override fun platformPlay(key: String, tracks: List<String>, loop: Boolean) {
                throw IllegalStateException("boom")
            }
        }
        audioPlayer.setPlaylist(key = "music", playlist = listOf("a"))

        audioPlayer.play(key = "music")

        assertEquals(expected = AudioPlayer.State.Idle, actual = audioPlayer.stateOf(key = "music"))
    }

    /** Verifies that an exception thrown by the platform's pause call is caught and force-stops playback. */
    @Test
    fun exceptionFromPlatformPauseForceStopsPlayback() = runUnitTest {
        val audioPlayer = object: AudioPlayer() {
            override val available: Boolean = true
            override fun platformPause(key: String) {
                throw IllegalStateException("boom")
            }
        }
        audioPlayer.setPlaylist(key = "music", playlist = listOf("a"))
        audioPlayer.play(key = "music")

        audioPlayer.pause(key = "music")

        assertEquals(expected = AudioPlayer.State.Idle, actual = audioPlayer.stateOf(key = "music"))
    }

    /** Verifies that an exception thrown by the platform's set playlist call is caught and leaves the playlist set and idle. */
    @Test
    fun exceptionFromPlatformSetPlaylistIsCaught() = runUnitTest {
        val audioPlayer = object: AudioPlayer() {
            override val available: Boolean = true
            override fun platformSetPlaylist(key: String, tracks: List<String>?) {
                throw IllegalStateException("boom")
            }
        }

        audioPlayer.setPlaylist(key = "music", playlist = listOf("a"))

        assertEquals(expected = AudioPlayer.State.Idle, actual = audioPlayer.stateOf(key = "music"))
    }

    /** Verifies that an exception thrown by the platform's stop call is caught and the playlist still transitions to idle. */
    @Test
    fun exceptionFromPlatformStopIsCaught() = runUnitTest {
        val audioPlayer = object: AudioPlayer() {
            override val available: Boolean = true
            override fun platformStop(key: String) {
                throw IllegalStateException("boom")
            }
        }
        audioPlayer.setPlaylist(key = "music", playlist = listOf("a"))
        audioPlayer.play(key = "music")

        audioPlayer.stop(key = "music")

        assertEquals(expected = AudioPlayer.State.Idle, actual = audioPlayer.stateOf(key = "music"))
    }

    /** Verifies that an exception thrown by the platform's dispose call is caught after playback has been stopped. */
    @Test
    fun exceptionFromPlatformDisposeIsCaught() = runUnitTest {
        val audioPlayer = object: AudioPlayer() {
            override val available: Boolean = true
            override fun platformDispose() {
                throw IllegalStateException("boom")
            }
        }
        audioPlayer.setPlaylist(key = "music", playlist = listOf("a"))
        audioPlayer.play(key = "music")

        audioPlayer.dispose()

        assertTrue(actual = audioPlayer.playlists.value.isEmpty())
    }

    /** Verifies that [AudioPlayer.create] produces a usable player instance without throwing. */
    @Test
    fun createProducesAUsablePlayer() = runUnitTest {
        val audioPlayer = AudioPlayer.create()

        assertNotNull(actual = audioPlayer)
        assertTrue(actual = audioPlayer.playlists.value.isEmpty())
    }
}
