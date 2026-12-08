package com.app.builder.core.media

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import com.app.builder.core.config.ClientFlags
import com.app.builder.test.TestCase

class MusicPlayerTest: TestCase() {

    override suspend fun beforeTest() {
        super.beforeTest()
        ClientFlags.set { it.copy(audio = true) }
    }

    /** A test fixture [MusicPlayer] that records every invoked action as an event. */
    private class RecordingMusicPlayer: MusicPlayer() {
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

        override fun platformSkip(key: String, index: Int, playing: Boolean) {
            events.add(element = "skip $key $index $playing")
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

        /**
         * Exposes the protected [onTrackChanged] for assertions.
         *
         * @param key The key of the playlist.
         * @param index The index of the track in the playback order.
         */
        fun callOnTrackChanged(key: String, index: Int) = onTrackChanged(key = key, index = index)
    }

    /**
     * Reads the state of the playlist of a key.
     *
     * @param key The key of the playlist.
     * @return The state, or `null` when the key has no playlist.
     */
    private fun MusicPlayer.stateOf(key: String): MusicPlayer.State? = playlists.value[key]?.state

    /** Verifies that setting a playlist then playing produces the expected event sequence and state transitions. */
    @Test
    fun setPlaylistAndPlayTransitionsToPlaying() = runUnitTest {
        val musicPlayer = RecordingMusicPlayer()
        assertTrue(actual = musicPlayer.playlists.value.isEmpty())

        musicPlayer.setPlaylist(key = "music", playlist = listOf("a", "b"))
        assertEquals(expected = MusicPlayer.Playlist(tracks = listOf("a", "b")), actual = musicPlayer.playlists.value["music"])

        musicPlayer.play(key = "music", loop = true)

        assertEquals(expected = listOf("setPlaylist music", "play music"), actual = musicPlayer.events)
        assertEquals(expected = listOf("a", "b") to true, actual = musicPlayer.played)
        assertEquals(expected = MusicPlayer.State.Playing, actual = musicPlayer.stateOf(key = "music"))
    }

    /** Verifies that each key keeps its own playlist and state. */
    @Test
    fun playlistsPlayIndependently() = runUnitTest {
        val musicPlayer = RecordingMusicPlayer()
        musicPlayer.setPlaylist(key = "music", playlist = listOf("a"))
        musicPlayer.setPlaylist(key = "effect", playlist = listOf("b"))

        musicPlayer.play(key = "music")
        musicPlayer.play(key = "effect")
        musicPlayer.pause(key = "music")

        assertEquals(expected = MusicPlayer.State.Paused, actual = musicPlayer.stateOf(key = "music"))
        assertEquals(expected = MusicPlayer.State.Playing, actual = musicPlayer.stateOf(key = "effect"))
    }

    /** Verifies that setting a `null` playlist removes the playlist of the key and releases it on the platform. */
    @Test
    fun setNullPlaylistRemovesIt() = runUnitTest {
        val musicPlayer = RecordingMusicPlayer()
        musicPlayer.setPlaylist(key = "music", playlist = listOf("a"))
        musicPlayer.events.clear()

        musicPlayer.setPlaylist(key = "music", playlist = null)

        assertEquals(expected = listOf("setPlaylist music"), actual = musicPlayer.events)
        assertNull(actual = musicPlayer.playlists.value["music"])
    }

    /** Verifies that setting a playlist on a key that is playing replaces it and leaves it idle. */
    @Test
    fun setPlaylistReplacesThePlayingOne() = runUnitTest {
        val musicPlayer = RecordingMusicPlayer()
        musicPlayer.setPlaylist(key = "music", playlist = listOf("a"))
        musicPlayer.play(key = "music")

        musicPlayer.setPlaylist(key = "music", playlist = listOf("b"))

        assertEquals(expected = MusicPlayer.Playlist(tracks = listOf("b")), actual = musicPlayer.playlists.value["music"])
    }

    /** Verifies that playing a key without a playlist, or with an empty one, is ignored. */
    @Test
    fun playWithoutTracksIsIgnored() = runUnitTest {
        val musicPlayer = RecordingMusicPlayer()
        musicPlayer.setPlaylist(key = "empty", playlist = emptyList())
        musicPlayer.events.clear()

        musicPlayer.play(key = "missing")
        musicPlayer.play(key = "empty")

        assertTrue(actual = musicPlayer.events.isEmpty())
        assertEquals(expected = MusicPlayer.State.Idle, actual = musicPlayer.stateOf(key = "empty"))
    }

    /** Verifies that pausing while playing transitions to paused. */
    @Test
    fun pauseTransitionsToPaused() = runUnitTest {
        val musicPlayer = RecordingMusicPlayer()
        musicPlayer.setPlaylist(key = "music", playlist = listOf("a", "b"))
        musicPlayer.play(key = "music")
        musicPlayer.events.clear()

        musicPlayer.pause(key = "music")

        assertEquals(expected = listOf("pause music"), actual = musicPlayer.events)
        assertEquals(expected = MusicPlayer.State.Paused, actual = musicPlayer.stateOf(key = "music"))
    }

    /** Verifies that pausing a playlist that is not playing is ignored. */
    @Test
    fun pauseWhileIdleIsIgnored() = runUnitTest {
        val musicPlayer = RecordingMusicPlayer()
        musicPlayer.setPlaylist(key = "music", playlist = listOf("a"))
        musicPlayer.events.clear()

        musicPlayer.pause(key = "music")

        assertTrue(actual = musicPlayer.events.isEmpty())
        assertEquals(expected = MusicPlayer.State.Idle, actual = musicPlayer.stateOf(key = "music"))
    }

    /** Verifies that playing again while paused resumes playback. */
    @Test
    fun playResumesFromPaused() = runUnitTest {
        val musicPlayer = RecordingMusicPlayer()
        musicPlayer.setPlaylist(key = "music", playlist = listOf("a"))
        musicPlayer.play(key = "music")
        musicPlayer.pause(key = "music")
        musicPlayer.events.clear()

        musicPlayer.play(key = "music")

        assertEquals(expected = listOf("resume music"), actual = musicPlayer.events)
        assertEquals(expected = MusicPlayer.State.Playing, actual = musicPlayer.stateOf(key = "music"))
    }

    /** Verifies that playing while already playing starts the playlist again from the beginning. */
    @Test
    fun playWhileAlreadyPlayingRestarts() = runUnitTest {
        val musicPlayer = RecordingMusicPlayer()
        musicPlayer.setPlaylist(key = "effect", playlist = listOf("a"))
        musicPlayer.play(key = "effect")
        musicPlayer.events.clear()

        musicPlayer.play(key = "effect")

        assertEquals(expected = listOf("play effect"), actual = musicPlayer.events)
        assertEquals(expected = MusicPlayer.State.Playing, actual = musicPlayer.stateOf(key = "effect"))
    }

    /** Verifies that shuffling keeps every resource of the playlist and that the playlist is played in its shuffled order. */
    @Test
    fun setPlaylistShufflesThePlaybackOrder() = runUnitTest {
        val musicPlayer = RecordingMusicPlayer()
        val playlist = listOf("a", "b", "c", "d")

        musicPlayer.setPlaylist(key = "music", playlist = playlist, shuffle = true)
        val tracks = assertNotNull(actual = musicPlayer.playlists.value["music"]?.tracks)
        assertEquals(expected = playlist, actual = tracks.sorted())

        musicPlayer.play(key = "music")

        assertEquals(expected = tracks to false, actual = musicPlayer.played)
    }

    /** Verifies that the index follows the track playing or paused, and that it is cleared once the playlist is idle. */
    @Test
    fun indexFollowsTheCurrentTrack() = runUnitTest {
        val musicPlayer = RecordingMusicPlayer()
        musicPlayer.setPlaylist(key = "music", playlist = listOf("a", "b"))
        assertNull(actual = musicPlayer.playlists.value["music"]?.index)

        musicPlayer.play(key = "music")
        assertEquals(expected = 0, actual = musicPlayer.playlists.value["music"]?.index)

        musicPlayer.callOnTrackChanged(key = "music", index = 1)
        musicPlayer.pause(key = "music")
        assertEquals(expected = 1, actual = musicPlayer.playlists.value["music"]?.index)

        musicPlayer.play(key = "music")
        assertEquals(expected = 1, actual = musicPlayer.playlists.value["music"]?.index)

        musicPlayer.stop(key = "music")
        assertNull(actual = musicPlayer.playlists.value["music"]?.index)

        musicPlayer.callOnTrackChanged(key = "music", index = 1)
        assertNull(actual = musicPlayer.playlists.value["music"]?.index)

        musicPlayer.play(key = "music")
        musicPlayer.callOnPlaylistEnded(key = "music")
        assertNull(actual = musicPlayer.playlists.value["music"]?.index)
    }

    /** Verifies that next and previous move through the tracks in both directions past the ends, keep the state, and are ignored while idle. */
    @Test
    fun nextAndPreviousMoveThroughTheTracks() = runUnitTest {
        val musicPlayer = RecordingMusicPlayer()
        musicPlayer.setPlaylist(key = "music", playlist = listOf("a", "b", "c"))
        musicPlayer.next(key = "music")
        assertNull(actual = musicPlayer.playlists.value["music"]?.index)

        musicPlayer.play(key = "music")
        musicPlayer.events.clear()

        musicPlayer.next(key = "music")
        assertEquals(expected = 1, actual = musicPlayer.playlists.value["music"]?.index)

        musicPlayer.previous(key = "music")
        musicPlayer.previous(key = "music")
        assertEquals(expected = 2, actual = musicPlayer.playlists.value["music"]?.index)
        assertEquals(expected = MusicPlayer.State.Playing, actual = musicPlayer.stateOf(key = "music"))

        musicPlayer.pause(key = "music")
        musicPlayer.next(key = "music")
        assertEquals(expected = 0, actual = musicPlayer.playlists.value["music"]?.index)
        assertEquals(expected = MusicPlayer.State.Paused, actual = musicPlayer.stateOf(key = "music"))
        assertEquals(
            expected = listOf("skip music 1 true", "skip music 0 true", "skip music 2 true", "pause music", "skip music 0 false"),
            actual = musicPlayer.events
        )
    }

    /** Verifies that stopping a playlist transitions it back to idle and keeps it set. */
    @Test
    fun stopTransitionsToIdle() = runUnitTest {
        val musicPlayer = RecordingMusicPlayer()
        musicPlayer.setPlaylist(key = "music", playlist = listOf("a"))
        musicPlayer.play(key = "music")
        musicPlayer.events.clear()

        musicPlayer.stop(key = "music")

        assertEquals(expected = listOf("stop music"), actual = musicPlayer.events)
        assertEquals(expected = MusicPlayer.State.Idle, actual = musicPlayer.stateOf(key = "music"))
    }

    /** Verifies that stopping a key without a playlist is ignored. */
    @Test
    fun stopWithoutPlaylistIsIgnored() = runUnitTest {
        val musicPlayer = RecordingMusicPlayer()

        musicPlayer.stop(key = "missing")

        assertTrue(actual = musicPlayer.events.isEmpty())
    }

    /** Verifies that stopping without a key stops every playlist. */
    @Test
    fun stopStopsEveryPlaylist() = runUnitTest {
        val musicPlayer = RecordingMusicPlayer()
        musicPlayer.setPlaylist(key = "music", playlist = listOf("a"))
        musicPlayer.setPlaylist(key = "effect", playlist = listOf("b"))
        musicPlayer.play(key = "music")
        musicPlayer.play(key = "effect")
        musicPlayer.events.clear()

        musicPlayer.stop()

        assertEquals(expected = listOf("stop music", "stop effect"), actual = musicPlayer.events)
        assertTrue(actual = musicPlayer.playlists.value.values.all { it.state == MusicPlayer.State.Idle })
    }

    /** Verifies that a playlist reaching its end transitions back to idle. */
    @Test
    fun endedPlaylistTransitionsToIdle() = runUnitTest {
        val musicPlayer = RecordingMusicPlayer()
        musicPlayer.setPlaylist(key = "effect", playlist = listOf("a"))
        musicPlayer.play(key = "effect")

        musicPlayer.callOnPlaylistEnded(key = "effect")

        assertEquals(expected = MusicPlayer.State.Idle, actual = musicPlayer.stateOf(key = "effect"))
    }

    /** Verifies that disabling the audio feature flag stops playback immediately, and that playing while it is off stops instead. */
    @Test
    fun disabledByFeatureFlagStopsImmediately() = runUnitTest {
        val musicPlayer = RecordingMusicPlayer()
        musicPlayer.setPlaylist(key = "music", playlist = listOf("a"))
        musicPlayer.play(key = "music")
        musicPlayer.events.clear()

        ClientFlags.set { it.copy(audio = false) }

        assertEquals(expected = listOf("stop music"), actual = musicPlayer.events)
        assertEquals(expected = MusicPlayer.State.Idle, actual = musicPlayer.stateOf(key = "music"))

        musicPlayer.play(key = "music")

        assertEquals(expected = listOf("stop music", "stop music"), actual = musicPlayer.events)
        assertEquals(expected = MusicPlayer.State.Idle, actual = musicPlayer.stateOf(key = "music"))
    }

    /** Verifies that disabling the audio feature flag makes pausing stop playback instead. */
    @Test
    fun disabledByFeatureFlagStopsOnPause() = runUnitTest {
        val musicPlayer = RecordingMusicPlayer()
        musicPlayer.setPlaylist(key = "music", playlist = listOf("a"))
        ClientFlags.set { it.copy(audio = false) }
        musicPlayer.events.clear()

        musicPlayer.pause(key = "music")

        assertEquals(expected = listOf("stop music"), actual = musicPlayer.events)
        assertEquals(expected = MusicPlayer.State.Idle, actual = musicPlayer.stateOf(key = "music"))
    }

    /** Verifies that playback actions are ignored while the player reports itself as unavailable. */
    @Test
    fun unavailablePlayerIgnoresPlaybackActions() = runUnitTest {
        val musicPlayer = MusicPlayer()

        musicPlayer.setPlaylist(key = "music", playlist = listOf("a"))
        musicPlayer.play(key = "music")
        musicPlayer.pause(key = "music")

        assertTrue(actual = musicPlayer.playlists.value.isEmpty())
    }

    /** Verifies that [MusicPlayer.isPlaying] defaults to false. */
    @Test
    fun isPlayingDefaultsToFalse() = runUnitTest {
        val musicPlayer = RecordingMusicPlayer()

        assertFalse(actual = musicPlayer.callIsPlaying(key = "music"))
    }

    /** Verifies that disposing the player stops playback, removes the playlists and releases platform resources. */
    @Test
    fun disposeStopsPlaybackAndReleasesPlatformResources() = runUnitTest {
        val musicPlayer = RecordingMusicPlayer()
        musicPlayer.setPlaylist(key = "music", playlist = listOf("a"))
        musicPlayer.play(key = "music")
        musicPlayer.events.clear()

        musicPlayer.dispose()

        assertEquals(expected = listOf("stop music", "dispose"), actual = musicPlayer.events)
        assertTrue(actual = musicPlayer.playlists.value.isEmpty())
    }

    /** Verifies that a player overriding only [MusicPlayer.available] can play, pause and resume through the default platform hooks. */
    @Test
    fun defaultPlatformHooksAllowPlayPauseAndResume() = runUnitTest {
        val musicPlayer = object: MusicPlayer() {
            override val available: Boolean = true
        }
        musicPlayer.setPlaylist(key = "music", playlist = listOf("a"))
        musicPlayer.play(key = "music")

        musicPlayer.pause(key = "music")
        assertEquals(expected = MusicPlayer.State.Paused, actual = musicPlayer.stateOf(key = "music"))

        musicPlayer.play(key = "music")
        assertEquals(expected = MusicPlayer.State.Playing, actual = musicPlayer.stateOf(key = "music"))
    }

    /** Verifies that an exception thrown by the platform's play call is caught and force-stops playback. */
    @Test
    fun exceptionFromPlatformPlayForceStopsPlayback() = runUnitTest {
        val musicPlayer = object: MusicPlayer() {
            override val available: Boolean = true
            override fun platformPlay(key: String, tracks: List<String>, loop: Boolean) {
                throw IllegalStateException("boom")
            }
        }
        musicPlayer.setPlaylist(key = "music", playlist = listOf("a"))

        musicPlayer.play(key = "music")

        assertEquals(expected = MusicPlayer.State.Idle, actual = musicPlayer.stateOf(key = "music"))
    }

    /** Verifies that an exception thrown by the platform's pause call is caught and force-stops playback. */
    @Test
    fun exceptionFromPlatformPauseForceStopsPlayback() = runUnitTest {
        val musicPlayer = object: MusicPlayer() {
            override val available: Boolean = true
            override fun platformPause(key: String) {
                throw IllegalStateException("boom")
            }
        }
        musicPlayer.setPlaylist(key = "music", playlist = listOf("a"))
        musicPlayer.play(key = "music")

        musicPlayer.pause(key = "music")

        assertEquals(expected = MusicPlayer.State.Idle, actual = musicPlayer.stateOf(key = "music"))
    }

    /** Verifies that an exception thrown by the platform's set playlist call is caught and leaves the playlist set and idle. */
    @Test
    fun exceptionFromPlatformSetPlaylistIsCaught() = runUnitTest {
        val musicPlayer = object: MusicPlayer() {
            override val available: Boolean = true
            override fun platformSetPlaylist(key: String, tracks: List<String>?) {
                throw IllegalStateException("boom")
            }
        }

        musicPlayer.setPlaylist(key = "music", playlist = listOf("a"))

        assertEquals(expected = MusicPlayer.State.Idle, actual = musicPlayer.stateOf(key = "music"))
    }

    /** Verifies that an exception thrown by the platform's stop call is caught and the playlist still transitions to idle. */
    @Test
    fun exceptionFromPlatformStopIsCaught() = runUnitTest {
        val musicPlayer = object: MusicPlayer() {
            override val available: Boolean = true
            override fun platformStop(key: String) {
                throw IllegalStateException("boom")
            }
        }
        musicPlayer.setPlaylist(key = "music", playlist = listOf("a"))
        musicPlayer.play(key = "music")

        musicPlayer.stop(key = "music")

        assertEquals(expected = MusicPlayer.State.Idle, actual = musicPlayer.stateOf(key = "music"))
    }

    /** Verifies that an exception thrown by the platform's dispose call is caught after playback has been stopped. */
    @Test
    fun exceptionFromPlatformDisposeIsCaught() = runUnitTest {
        val musicPlayer = object: MusicPlayer() {
            override val available: Boolean = true
            override fun platformDispose() {
                throw IllegalStateException("boom")
            }
        }
        musicPlayer.setPlaylist(key = "music", playlist = listOf("a"))
        musicPlayer.play(key = "music")

        musicPlayer.dispose()

        assertTrue(actual = musicPlayer.playlists.value.isEmpty())
    }

    /** Verifies that [MusicPlayer.create] produces a usable player instance without throwing. */
    @Test
    fun createProducesAUsablePlayer() = runUnitTest {
        val musicPlayer = MusicPlayer.create()

        assertNotNull(actual = musicPlayer)
        assertTrue(actual = musicPlayer.playlists.value.isEmpty())
    }
}
