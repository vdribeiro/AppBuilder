package com.app.builder.core.media

import kotlinx.cinterop.ExperimentalForeignApi
import platform.AVFAudio.AVAudioPlayer
import platform.AVFAudio.AVAudioPlayerDelegateProtocol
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
import platform.Foundation.NSURL
import platform.darwin.NSObject
import platform.darwin.NSObjectProtocol
import com.app.builder.core.platform.observe
import com.app.builder.test.ExcludeFromTesting

/** Apple [AudioPlayer] implementation where the file type of a track decides how it plays: a WAV track from memory as a [Sound], any other track with an AVFoundation [AVPlayer]. */
@ExcludeFromTesting
internal class AppleAudioPlayer: AudioPlayer() {

    /**
     * The playback of one playlist.
     *
     * @property tracks The resources to play, in playback order.
     * @property loop If true, repeats the playlist indefinitely.
     * @property index Index of the currently active track.
     * @property sounds The decoded WAV tracks of the playlist, by their resource.
     * @property track The resource [player] holds.
     * @property endOfSongObserver Observer registered for the held track's end-of-playback notification, used to advance to the next track.
     * @property player The AVFoundation's [AVPlayer] instance playing the tracks that are not WAV.
     */
    private class Playback(
        var tracks: List<String>,
        var loop: Boolean = false,
        var index: Int = 0,
        val sounds: MutableMap<String, Sound> = mutableMapOf(),
        var track: String? = null,
        var endOfSongObserver: NSObjectProtocol? = null,
        var player: AVPlayer? = null,
    )

    /**
     * A WAV track held in memory by an [AVAudioPlayer] with its audio buffers already filled.
     *
     * @property player The [AVAudioPlayer] instance.
     * @property delegate The delegate reporting the end of the track, held here as [player] does not retain it.
     */
    private class Sound(val player: AVAudioPlayer, val delegate: SoundDelegate)

    /**
     * Reports when an [AVAudioPlayer] plays its track to the end.
     *
     * @property onEnd Callback invoked when the track ends.
     */
    private class SoundDelegate(private val onEnd: () -> Unit): NSObject(), AVAudioPlayerDelegateProtocol {
        override fun audioPlayerDidFinishPlaying(player: AVAudioPlayer, successfully: Boolean) {
            onEnd()
        }
    }

    /** The playback of each playlist, by its key. */
    private val playbacks = mutableMapOf<String, Playback>()

    override val available: Boolean = true

    override fun isPlaying(key: String): Boolean {
        super.isPlaying(key = key)
        val playback = playbacks[key] ?: return false
        return playback.sound()?.player?.playing ?: (playback.player?.let { it.rate != 0.0f } == true)
    }

    override fun platformSetPlaylist(key: String, tracks: List<String>?) {
        super.platformSetPlaylist(key = key, tracks = tracks)
        playbacks.remove(key = key)?.let { release(playback = it) }
        if (tracks.isNullOrEmpty()) return
        playbacks[key] = Playback(tracks = tracks).also { playback ->
            tracks.filter { it.isSound() }.forEach { playback.sounds.getOrPut(key = it) { load(key = key, playback = playback, trackPath = it) } }
            tracks.firstOrNull { !it.isSound() }?.let { prepare(key = key, playback = playback, trackPath = it) }
        }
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
        val playback = playbacks[key] ?: return
        playback.sound()?.player?.play() ?: playback.player?.play()
    }

    override fun platformPause(key: String) {
        super.platformPause(key = key)
        val playback = playbacks[key] ?: return
        playback.sound()?.player?.pause() ?: playback.player?.pause()
    }

    override fun platformStop(key: String) {
        super.platformStop(key = key)
        val playback = playbacks[key] ?: return
        silence(playback = playback)
        playback.player?.rewind()
        playback.index = 0
    }

    /** AVPlayer requires no explicit release call; ensures no notification observer is left registered past the player's lifetime. */
    override fun platformDispose() {
        super.platformDispose()
        playbacks.values.forEach { release(playback = it) }
        playbacks.clear()
    }

    /**
     * Checks if a track plays as a [Sound], which is decided by its file type.
     *
     * @return `true` for a WAV track, `false` otherwise.
     */
    private fun String.isSound(): Boolean = endsWith(suffix = SOUND_EXTENSION, ignoreCase = true)

    /**
     * Gets the [Sound] of the currently active track of a playback.
     *
     * @return The [Sound], or `null` when the track is not a WAV track.
     */
    private fun Playback.sound(): Sound? = tracks.getOrNull(index = index)?.let { sounds[it] }

    /**
     * Resolves a track from the main app bundle, which is where the resource files are copied to.
     *
     * @param trackPath The resource to resolve.
     * @return The URL of the resource.
     */
    private fun resourceUrl(trackPath: String): NSURL = NSBundle.mainBundle.URLForResource(
        name = trackPath.substringBeforeLast(delimiter = '.'),
        withExtension = trackPath.substringAfterLast(delimiter = '.'),
    ) ?: error(message = "Unable to get resource $trackPath")

    /**
     * Plays the track at an index of a playback from its beginning, silencing the track the playback was playing.
     *
     * @param key The key of the playlist.
     * @param playback The playback to start.
     * @param index Index of the track to play.
     */
    private fun start(key: String, playback: Playback, index: Int) {
        val trackPath = playback.tracks.getOrNull(index = index) ?: error(message = "Unable to get track at index $index")
        playback.index = index
        silence(playback = playback)
        if (trackPath.isSound()) {
            playback.sounds.getOrPut(key = trackPath) { load(key = key, playback = playback, trackPath = trackPath) }.player.play()
        } else {
            prepare(key = key, playback = playback, trackPath = trackPath)
            playback.player?.apply {
                rewind()
                play()
            }
        }
    }

    /**
     * Moves a playback to its next track once the active one ends, ending the playlist after the last track unless it loops.
     *
     * @param key The key of the playlist.
     * @param playback The playback to advance.
     */
    private fun advance(key: String, playback: Playback) {
        if (playbacks[key] !== playback) return
        val nextIndex = playback.index + 1
        if (!playback.loop && nextIndex >= playback.tracks.size) {
            playback.index = 0
            playback.player?.rewind()
            onPlaylistEnded(key = key)
        } else {
            start(key = key, playback = playback, index = nextIndex % playback.tracks.size)
        }
    }

    /**
     * Pauses whatever a playback is playing and rewinds its sounds.
     *
     * @param playback The playback to silence.
     */
    private fun silence(playback: Playback) {
        playback.sounds.values.forEach {
            it.player.pause()
            it.player.currentTime = 0.0
        }
        playback.player?.pause()
    }

    /**
     * Makes the player of a playback hold a track, creating the player when the playback has none.
     *
     * @param key The key of the playlist.
     * @param playback The playback to prepare.
     * @param trackPath The resource to hold.
     */
    private fun prepare(key: String, playback: Playback, trackPath: String) {
        val player = playback.player ?: AVPlayer().also { playback.player = it }
        if (playback.track == trackPath) return
        val playerItem = AVPlayerItem(uRL = resourceUrl(trackPath = trackPath))

        // Remove the previous observer before registering a new one to avoid duplicate callbacks.
        playback.endOfSongObserver?.let { NSNotificationCenter.defaultCenter.removeObserver(observer = it) }
        playback.endOfSongObserver = NSNotificationCenter.defaultCenter.observe(
            name = AVPlayerItemDidPlayToEndTimeNotification,
            key = playerItem,
        ) {
            advance(key = key, playback = playback)
        }
        playback.track = trackPath
        player.replaceCurrentItemWithPlayerItem(item = playerItem)
    }

    /**
     * Decodes a WAV track into a [Sound] that advances the playback when it ends.
     *
     * @param key The key of the playlist.
     * @param playback The playback the sound belongs to.
     * @param trackPath The resource to decode.
     * @return The loaded [Sound].
     */
    @OptIn(ExperimentalForeignApi::class)
    private fun load(key: String, playback: Playback, trackPath: String): Sound {
        val delegate = SoundDelegate { advance(key = key, playback = playback) }
        val player = AVAudioPlayer(contentsOfURL = resourceUrl(trackPath = trackPath), error = null)
        player.delegate = delegate
        player.prepareToPlay()
        return Sound(player = player, delegate = delegate)
    }

    /**
     * Stops a playback, releases its sounds and removes its notification observer.
     *
     * @param playback The playback to release.
     */
    private fun release(playback: Playback) {
        playback.sounds.values.forEach {
            it.player.delegate = null
            it.player.stop()
        }
        playback.sounds.clear()
        playback.player?.pause()
        playback.player?.replaceCurrentItemWithPlayerItem(item = null)
        playback.endOfSongObserver?.let { NSNotificationCenter.defaultCenter.removeObserver(observer = it) }
        playback.endOfSongObserver = null
    }

    /** Moves the player back to the beginning of the track it holds. */
    @OptIn(ExperimentalForeignApi::class)
    private fun AVPlayer.rewind() {
        seekToTime(time = CMTimeMake(value = 0, timescale = 1))
    }

    companion object {
        /** The extension of the tracks that play as a [Sound]. */
        private const val SOUND_EXTENSION = ".wav"
    }
}

internal actual fun createAudioPlayer(): AudioPlayer = AppleAudioPlayer()
