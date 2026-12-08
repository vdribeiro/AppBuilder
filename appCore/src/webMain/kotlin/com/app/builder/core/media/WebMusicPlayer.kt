package com.app.builder.core.media

import kotlinx.browser.document
import org.w3c.dom.HTMLAudioElement
import com.app.builder.test.ExcludeFromTesting

/** Web [MusicPlayer] implementation backed by one [HTMLAudioElement] per playlist. */
@ExcludeFromTesting
internal class WebMusicPlayer: MusicPlayer() {

    /**
     * The playback of one playlist.
     *
     * @property tracks The resources to play, in playback order.
     * @property loop If true, repeats the playlist indefinitely.
     * @property index Index of the currently active track.
     * @property track The resource [player] holds.
     * @property player The [HTMLAudioElement] instance reused across tracks. `preload = "auto"` hints to the browser to buffer the track proactively.
     */
    private class Playback(
        var tracks: List<String>,
        var loop: Boolean = false,
        var index: Int = 0,
        var track: String? = null,
        val player: HTMLAudioElement = (document.createElement(localName = "audio") as HTMLAudioElement).apply { preload = "auto" },
    )

    /** The playback of each playlist, by its key. */
    private val playbacks = mutableMapOf<String, Playback>()

    override val available: Boolean = true

    override fun isPlaying(key: String): Boolean {
        super.isPlaying(key = key)
        return playbacks[key]?.player?.let { !it.paused && !it.ended } == true
    }

    override fun platformSetPlaylist(key: String, tracks: List<String>?) {
        super.platformSetPlaylist(key = key, tracks = tracks)
        playbacks.remove(key = key)?.let { release(playback = it) }
        if (tracks.isNullOrEmpty()) return
        playbacks[key] = create(key = key, tracks = tracks).also { prepare(playback = it, index = 0) }
    }

    override fun platformPlay(key: String, tracks: List<String>, loop: Boolean) {
        super.platformPlay(key = key, tracks = tracks, loop = loop)
        val playback = playbacks.getOrPut(key = key) { create(key = key, tracks = tracks) }
        playback.tracks = tracks
        playback.loop = loop
        start(playback = playback, index = 0)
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
        if (playing) return start(playback = playback, index = index)
        prepare(playback = playback, index = index)
        playback.player.currentTime = 0.0
    }

    override fun platformStop(key: String) {
        super.platformStop(key = key)
        playbacks[key]?.player?.apply {
            pause()
            currentTime = 0.0
        }
    }

    override fun platformDispose() {
        super.platformDispose()
        playbacks.values.forEach { release(playback = it) }
        playbacks.clear()
    }

    /**
     * Creates the playback of a playlist, advancing to the next track whenever one ends.
     *
     * @param key The key of the playlist.
     * @param tracks The resources to play, in playback order.
     * @return The new [Playback].
     */
    private fun create(key: String, tracks: List<String>): Playback = Playback(tracks = tracks).also { playback ->
        playback.player.onended = {
            val nextIndex = playback.index + 1
            if (!playback.loop && nextIndex >= playback.tracks.size) {
                playback.player.currentTime = 0.0
                onPlaylistEnded(key = key)
            } else {
                start(playback = playback, index = nextIndex % playback.tracks.size)
                onTrackChanged(key = key, index = playback.index)
            }
        }
    }

    /**
     * Makes the element of a playback hold the track at an index and buffer it.
     *
     * @param playback The playback to prepare.
     * @param index Index of the track to hold.
     */
    private fun prepare(playback: Playback, index: Int) {
        val trackPath = playback.tracks.getOrNull(index = index) ?: error(message = "Unable to get track at index $index")
        playback.index = index
        if (playback.track == trackPath) return
        playback.track = trackPath
        playback.player.apply {
            src = trackPath
            load()
        }
    }

    /**
     * Plays the track at an index of a playback from its beginning.
     *
     * @param playback The playback to start.
     * @param index Index of the track to play.
     */
    private fun start(playback: Playback, index: Int) {
        prepare(playback = playback, index = index)
        playback.player.apply {
            currentTime = 0.0
            play()
        }
    }

    /**
     * Stops the element of a playback and detaches its end-of-track handler.
     *
     * @param playback The playback to release.
     */
    private fun release(playback: Playback) {
        // Pausing and setting currentTime may not stop buffering.
        // We need to remove 'src' and call load() to abort any pending network request and reset the element to an idle state.
        playback.player.apply {
            onended = null
            pause()
            removeAttribute(qualifiedName = "src")
            load()
        }
    }
}

internal actual fun createMusicPlayer(): MusicPlayer = WebMusicPlayer()
