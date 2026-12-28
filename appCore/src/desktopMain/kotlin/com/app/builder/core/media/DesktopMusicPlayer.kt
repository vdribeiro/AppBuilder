package com.app.builder.core.media

import javafx.scene.media.Media
import javafx.scene.media.MediaPlayer
import javafx.util.Duration
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import com.app.builder.core.coroutine.Dispatcher
import com.app.builder.core.telemetry.Telemetry
import com.app.builder.test.ExcludeFromTesting

/** Desktop [MusicPlayer] implementation backed by one JavaFX [MediaPlayer] per playlist. */
@ExcludeFromTesting
internal class DesktopMusicPlayer: MusicPlayer() {

    /**
     * The playback of one playlist.
     *
     * @property tracks The resources to play, in playback order.
     * @property loop If true, repeats the playlist indefinitely.
     * @property index Index of the currently active track.
     * @property track The resource [player] holds.
     * @property player The JavaFX [MediaPlayer] instance.
     */
    private class Playback(
        var tracks: List<String>,
        var loop: Boolean = false,
        var index: Int = 0,
        var track: String? = null,
        var player: MediaPlayer? = null,
    )

    /** The playback of each playlist, by its key. */
    private val playbacks = mutableMapOf<String, Playback>()
    /** Scope running the end-of-track handling on [Dispatcher.Main]. */
    private val scope = CoroutineScope(context = SupervisorJob())

    override val available: Boolean = true

    override fun isPlaying(key: String): Boolean {
        super.isPlaying(key = key)
        return playbacks[key]?.player?.status == MediaPlayer.Status.PLAYING
    }

    override fun platformSetPlaylist(key: String, tracks: List<String>?) {
        super.platformSetPlaylist(key = key, tracks = tracks)
        playbacks.remove(key = key)?.player?.apply {
            stop()
            dispose()
        }
        if (tracks.isNullOrEmpty()) return
        playbacks[key] = Playback(tracks = tracks).also { prepare(key = key, playback = it, index = 0) }
    }

    override fun platformPlay(key: String, tracks: List<String>, loop: Boolean) {
        super.platformPlay(key = key, tracks = tracks, loop = loop)
        val playback = playbacks.getOrPut(key = key) { Playback(tracks = tracks) }
        playback.tracks = tracks
        playback.loop = loop
        start(key = key, playback = playback, index = 0)
    }

    override fun platformResume(key: String) {
        super.platformResume(key = key)
        playbacks[key]?.player?.play()
    }

    override fun platformPause(key: String) {
        super.platformPause(key = key)
        playbacks[key]?.player?.pause()
    }

    override fun platformSkip(key: String, index: Int, playing: Boolean) {
        super.platformSkip(key = key, index = index, playing = playing)
        val playback = playbacks[key] ?: return
        if (playing) return start(key = key, playback = playback, index = index)
        prepare(key = key, playback = playback, index = index)
        playback.player?.seek(Duration.ZERO)
    }

    override fun platformStop(key: String) {
        super.platformStop(key = key)
        playbacks[key]?.player?.stop()
    }

    override fun platformDispose() {
        super.platformDispose()
        scope.cancel()
        playbacks.values.forEach { it.player?.dispose() }
        playbacks.clear()
    }

    /**
     * Makes the player of a playback hold the track at an index, creating a new player when it holds another track.
     *
     * @param key The key of the playlist.
     * @param playback The playback to prepare.
     * @param index Index of the track to hold.
     */
    private fun prepare(key: String, playback: Playback, index: Int) {
        val trackPath = playback.tracks.getOrNull(index = index) ?: error(message = "Unable to get track at index $index")
        playback.index = index
        if (playback.track == trackPath && playback.player != null) return

        // Resources are resolved via the thread's context class loader, which on JVM points to the JAR's root where the resource files are placed.
        val resourceUrl = Thread.currentThread().contextClassLoader.getResource(trackPath) ?: error(message = "Unable to get resource for $trackPath")

        // The MediaPlayer is bound to a single Media source, so each track requires a new instance.
        // The previous player is disposed before creating the next one to release the underlying native media resources.
        playback.player?.apply {
            stop()
            dispose()
        }
        playback.track = trackPath
        playback.player = MediaPlayer(Media(resourceUrl.toString())).apply {
            setOnEndOfMedia {
                scope.launch(context = Dispatcher.Main) {
                    if (playbacks[key]?.player !== this@apply) return@launch
                    runCatching {
                        // Stopping rewinds the player, so the same track can be played again.
                        stop()
                        val nextIndex = playback.index + 1
                        if (!playback.loop && nextIndex >= playback.tracks.size) {
                            onPlaylistEnded(key = key)
                        } else {
                            start(key = key, playback = playback, index = nextIndex % playback.tracks.size)
                            onTrackChanged(key = key, index = playback.index)
                        }
                    }.onFailure {
                        Telemetry.error(tag = TAG, message = "Unable to advance to the next track", throwable = it)
                    }
                }
            }
        }
    }

    /**
     * Plays the track at an index of a playback from its beginning.
     *
     * @param key The key of the playlist.
     * @param playback The playback to start.
     * @param index Index of the track to play.
     */
    private fun start(key: String, playback: Playback, index: Int) {
        prepare(key = key, playback = playback, index = index)
        playback.player?.apply {
            seek(Duration.ZERO)
            play()
        }
    }

    companion object {
        private const val TAG = "DesktopMusicPlayer"
    }
}

internal actual fun createMusicPlayer(): MusicPlayer = DesktopMusicPlayer()
