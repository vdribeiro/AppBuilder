package com.app.builder.core.media

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicInteger
import javax.sound.sampled.AudioSystem
import javax.sound.sampled.SourceDataLine
import javafx.scene.media.Media
import javafx.scene.media.MediaPlayer
import javafx.util.Duration
import com.app.builder.core.flow.Dispatcher
import com.app.builder.core.telemetry.Telemetry
import com.app.builder.test.ExcludeFromTesting

/** Desktop [AudioPlayer] implementation where the file type of a track decides how it plays: a WAV track from memory as a [Sound], any other track with a JavaFX [MediaPlayer]. */
@ExcludeFromTesting
internal class DesktopAudioPlayer: AudioPlayer() {

    /**
     * The playback of one playlist.
     *
     * @property tracks The resources to play, in playback order.
     * @property loop If true, repeats the playlist indefinitely.
     * @property index Index of the currently active track.
     * @property sounds The decoded WAV tracks of the playlist, by their resource.
     * @property track The resource [player] holds.
     * @property player The JavaFX [MediaPlayer] instance playing the tracks that are not WAV.
     */
    private class Playback(
        var tracks: List<String>,
        var loop: Boolean = false,
        var index: Int = 0,
        val sounds: MutableMap<String, Sound> = mutableMapOf(),
        var track: String? = null,
        var player: MediaPlayer? = null,
    )

    /**
     * A decoded WAV track written to an audio line that stays open, so its playback starts without preparing anything.
     *
     * @property data The decoded audio of the track.
     * @property line The open and started audio line the audio is written to.
     * @property writer Counts the writes started or interrupted; a write stops as soon as it is not the latest one.
     * @property offset The position in [data] written last, where a paused track resumes.
     */
    private class Sound(
        val data: ByteArray,
        val line: SourceDataLine,
        val writer: AtomicInteger = AtomicInteger(),
        @Volatile var offset: Int = 0,
    )

    /** The playback of each playlist, by its key. */
    private val playbacks = mutableMapOf<String, Playback>()
    /** Scope writing the sounds and running the end-of-track handling on [Dispatcher.Main]. */
    private val scope = CoroutineScope(context = SupervisorJob())

    override val available: Boolean = true

    override fun isPlaying(key: String): Boolean {
        super.isPlaying(key = key)
        val playback = playbacks[key] ?: return false
        return playback.sound()?.line?.isActive ?: (playback.player?.status == MediaPlayer.Status.PLAYING)
    }

    override fun platformSetPlaylist(key: String, tracks: List<String>?) {
        super.platformSetPlaylist(key = key, tracks = tracks)
        playbacks.remove(key = key)?.let { release(playback = it) }
        if (tracks.isNullOrEmpty()) return
        playbacks[key] = Playback(tracks = tracks).also { playback ->
            tracks.filter { it.isSound() }.forEach { playback.sounds.getOrPut(key = it) { load(trackPath = it) } }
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
        playback.sound()?.let { write(key = key, playback = playback, sound = it, offset = it.offset) } ?: playback.player?.play()
    }

    override fun platformPause(key: String) {
        super.platformPause(key = key)
        val playback = playbacks[key] ?: return
        playback.sound()?.let { interrupt(sound = it) } ?: playback.player?.pause()
    }

    override fun platformStop(key: String) {
        super.platformStop(key = key)
        val playback = playbacks[key] ?: return
        playback.sounds.values.forEach {
            interrupt(sound = it)
            it.offset = 0
        }
        playback.player?.stop()
        playback.index = 0
    }

    override fun platformDispose() {
        super.platformDispose()
        scope.cancel()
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
     * Plays the track at an index of a playback from its beginning, silencing the track the playback was playing.
     *
     * @param key The key of the playlist.
     * @param playback The playback to start.
     * @param index Index of the track to play.
     */
    private fun start(key: String, playback: Playback, index: Int) {
        val trackPath = playback.tracks.getOrNull(index = index) ?: error(message = "Unable to get track at index $index")
        playback.index = index
        if (trackPath.isSound()) {
            val sound = playback.sounds.getOrPut(key = trackPath) { load(trackPath = trackPath) }
            playback.player?.stop()
            playback.sounds.values.forEach { if (it !== sound) interrupt(sound = it) }
            write(key = key, playback = playback, sound = sound, offset = 0)
        } else {
            playback.sounds.values.forEach { interrupt(sound = it) }
            prepare(key = key, playback = playback, trackPath = trackPath)
            playback.player?.apply {
                seek(Duration.ZERO)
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
        runCatching {
            val nextIndex = playback.index + 1
            if (!playback.loop && nextIndex >= playback.tracks.size) {
                playback.index = 0
                onPlaylistEnded(key = key)
            } else {
                start(key = key, playback = playback, index = nextIndex % playback.tracks.size)
            }
        }.onFailure {
            Telemetry.error(tag = TAG, message = "Unable to advance to the next track", throwable = it)
        }
    }

    /**
     * Makes the player of a playback hold a track, creating a new player when it holds another track.
     *
     * @param key The key of the playlist.
     * @param playback The playback to prepare.
     * @param trackPath The resource to hold.
     */
    private fun prepare(key: String, playback: Playback, trackPath: String) {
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
                    // Stopping rewinds the player, so the same track can be played again.
                    stop()
                    advance(key = key, playback = playback)
                }
            }
        }
    }

    /**
     * Decodes a WAV track into a [Sound] with its audio line open and started.
     *
     * @param trackPath The resource to decode.
     * @return The loaded [Sound].
     */
    private fun load(trackPath: String): Sound {
        val resourceUrl = Thread.currentThread().contextClassLoader.getResource(trackPath) ?: error(message = "Unable to get resource for $trackPath")
        return AudioSystem.getAudioInputStream(resourceUrl).use { stream ->
            val line = AudioSystem.getSourceDataLine(stream.format).apply {
                // A small line buffer keeps the delay between writing the audio and hearing it short.
                open(stream.format, stream.format.frameSize * LINE_BUFFER_FRAMES)
                start()
            }
            Sound(data = stream.readAllBytes(), line = line)
        }
    }

    /**
     * Writes the audio of a sound to its line from an offset, replacing the write the sound had, and advances the playback once all of it has played.
     *
     * @param key The key of the playlist.
     * @param playback The playback the sound belongs to.
     * @param sound The sound to play.
     * @param offset The position in the audio to start from.
     */
    private fun write(key: String, playback: Playback, sound: Sound, offset: Int) {
        val writer = sound.writer.incrementAndGet()
        sound.line.flush()
        scope.launch(context = Dispatcher.IO) {
            val chunk = sound.line.format.frameSize * WRITE_FRAMES
            var position = offset
            // Writing in small chunks lets a newer write take over the line without waiting for this one.
            while (position < sound.data.size && sound.writer.get() == writer) {
                position += sound.line.write(sound.data, position, minOf(a = chunk, b = sound.data.size - position))
                sound.offset = position
            }
            if (sound.writer.get() != writer) return@launch
            sound.line.drain()
            launch(context = Dispatcher.Main) {
                if (playbacks[key] !== playback || sound.writer.get() != writer) return@launch
                sound.offset = 0
                advance(key = key, playback = playback)
            }
        }
    }

    /**
     * Stops the write of a sound, dropping the audio its line has not played yet.
     *
     * @param sound The sound to interrupt.
     */
    private fun interrupt(sound: Sound) {
        sound.writer.incrementAndGet()
        sound.line.flush()
    }

    /**
     * Stops a playback and releases its native media resources.
     *
     * @param playback The playback to release.
     */
    private fun release(playback: Playback) {
        playback.sounds.values.forEach {
            it.writer.incrementAndGet()
            it.line.close()
        }
        playback.sounds.clear()
        playback.player?.apply {
            stop()
            dispose()
        }
    }

    companion object {
        private const val TAG = "DesktopAudioPlayer"
        /** The extension of the tracks that play as a [Sound]. */
        private const val SOUND_EXTENSION = ".wav"
        /** The size of a sound's line buffer, in frames. */
        private const val LINE_BUFFER_FRAMES = 1024
        /** The frames of a sound written to its line at a time. */
        private const val WRITE_FRAMES = 128
    }
}

internal actual fun createAudioPlayer(): AudioPlayer = DesktopAudioPlayer()
