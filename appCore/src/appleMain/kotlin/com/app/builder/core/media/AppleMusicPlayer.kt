package com.app.builder.core.media

import kotlinx.cinterop.ExperimentalForeignApi
import platform.AVFoundation.AVPlayer
import platform.AVFoundation.AVPlayerItem
import platform.AVFoundation.AVPlayerItemDidPlayToEndTimeNotification
import platform.AVFoundation.pause
import platform.AVFoundation.play
import platform.AVFoundation.rate
import platform.AVFoundation.replaceCurrentItemWithPlayerItem
import platform.AVFoundation.seekToTime
import platform.CoreMedia.CMTimeMake
import platform.Foundation.NSBundle
import platform.Foundation.NSNotificationCenter
import platform.darwin.NSObjectProtocol
import com.app.builder.core.platform.observe
import com.app.builder.test.ExcludeFromTesting

/** Apple [MusicPlayer] implementation backed by one AVFoundation [AVPlayer] per playlist. */
@ExcludeFromTesting
internal class AppleMusicPlayer: MusicPlayer() {

    /**
     * The playback of one playlist.
     *
     * @property tracks The resources to play, in playback order.
     * @property loop If true, repeats the playlist indefinitely.
     * @property index Index of the currently active track.
     * @property track The resource [player] holds.
     * @property endOfSongObserver Observer registered for the held track's end-of-playback notification, used to advance to the next track.
     * @property player The AVFoundation's [AVPlayer] instance.
     */
    private class Playback(
        var tracks: List<String>,
        var loop: Boolean = false,
        var index: Int = 0,
        var track: String? = null,
        var endOfSongObserver: NSObjectProtocol? = null,
        val player: AVPlayer = AVPlayer(),
    )

    /** The playback of each playlist, by its key. */
    private val playbacks = mutableMapOf<String, Playback>()

    override val available: Boolean = true

    override fun isPlaying(key: String): Boolean {
        super.isPlaying(key = key)
        return playbacks[key]?.player?.let { it.rate != 0.0f } == true
    }

    override fun platformSetPlaylist(key: String, tracks: List<String>?) {
        super.platformSetPlaylist(key = key, tracks = tracks)
        playbacks.remove(key = key)?.let { release(playback = it) }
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
        playback.player.rewind()
    }

    override fun platformStop(key: String) {
        super.platformStop(key = key)
        playbacks[key]?.player?.apply {
            pause()
            rewind()
        }
    }

    /** AVPlayer requires no explicit release call; ensures no notification observer is left registered past the player's lifetime. */
    override fun platformDispose() {
        super.platformDispose()
        playbacks.values.forEach { release(playback = it) }
        playbacks.clear()
    }

    /**
     * Makes the player of a playback hold the track at an index.
     *
     * @param key The key of the playlist.
     * @param playback The playback to prepare.
     * @param index Index of the track to hold.
     */
    private fun prepare(key: String, playback: Playback, index: Int) {
        val trackPath = playback.tracks.getOrNull(index = index) ?: error(message = "Unable to get track at index $index")
        playback.index = index
        if (playback.track == trackPath) return

        // Track resources are resolved from the main app bundle, which is where the resource files are copied to.
        val resourceUrl = NSBundle.mainBundle.URLForResource(
            name = trackPath.substringBeforeLast(delimiter = '.'),
            withExtension = trackPath.substringAfterLast(delimiter = '.'),
        ) ?: error(message = "Unable to get resource $trackPath")
        val playerItem = AVPlayerItem(uRL = resourceUrl)

        // Remove the previous observer before registering a new one to avoid duplicate callbacks.
        playback.endOfSongObserver?.let { NSNotificationCenter.defaultCenter.removeObserver(observer = it) }
        playback.endOfSongObserver = NSNotificationCenter.defaultCenter.observe(
            name = AVPlayerItemDidPlayToEndTimeNotification,
            key = playerItem,
        ) {
            val nextIndex = playback.index + 1
            if (!playback.loop && nextIndex >= playback.tracks.size) {
                playback.player.rewind()
                onPlaylistEnded(key = key)
            } else {
                start(key = key, playback = playback, index = nextIndex % playback.tracks.size)
                onTrackChanged(key = key, index = playback.index)
            }
        }
        playback.track = trackPath
        playback.player.replaceCurrentItemWithPlayerItem(item = playerItem)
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
        playback.player.apply {
            rewind()
            play()
        }
    }

    /**
     * Stops the player of a playback and removes its notification observer.
     *
     * @param playback The playback to release.
     */
    private fun release(playback: Playback) {
        playback.player.pause()
        playback.player.replaceCurrentItemWithPlayerItem(item = null)
        playback.endOfSongObserver?.let { NSNotificationCenter.defaultCenter.removeObserver(observer = it) }
        playback.endOfSongObserver = null
    }

    /** Moves the player back to the beginning of the track it holds. */
    private fun AVPlayer.rewind() {
        seekToTime(time = CMTimeMake(value = 0, timescale = 1))
    }
}

internal actual fun createMusicPlayer(): MusicPlayer = AppleMusicPlayer()
