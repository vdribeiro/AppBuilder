package com.app.builder.core.media


import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.MediaMetadataRetriever
import android.media.SoundPool
import android.os.SystemClock
import androidx.core.net.toUri
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import com.app.builder.applicationContext
import com.app.builder.core.flow.Dispatcher
import com.app.builder.core.telemetry.Telemetry
import com.app.builder.test.ExcludeFromTesting

/** Android [AudioPlayer] implementation where the file type of a track decides how it plays: a WAV track from memory as a [Sound] of a [SoundPool], any other track with a Media3 [ExoPlayer]. */
@ExcludeFromTesting
internal class AndroidAudioPlayer: AudioPlayer() {

    /**
     * The playback of one playlist.
     *
     * @property tracks The resources to play, in playback order.
     * @property loop If true, repeats the playlist indefinitely.
     * @property index Index of the currently active track.
     * @property sounds The decoded WAV tracks of the playlist, by their resource.
     * @property soundEnd The wait for the end of the playing sound, as a [SoundPool] does not report it.
     * @property soundEndsAt The elapsed realtime at which the playing sound ends, in milliseconds.
     * @property soundRemaining What was left of the sound when it was paused, in milliseconds.
     * @property track The resource [player] holds.
     * @property player The ExoPlayer instance playing the tracks that are not WAV.
     */
    private class Playback(
        var tracks: List<String>,
        var loop: Boolean = false,
        var index: Int = 0,
        val sounds: MutableMap<String, Sound> = mutableMapOf(),
        var soundEnd: Job? = null,
        var soundEndsAt: Long = 0L,
        var soundRemaining: Long = 0L,
        var track: String? = null,
        var player: ExoPlayer? = null,
    )

    /**
     * A WAV track decoded by the [SoundPool].
     *
     * @property id The id the [SoundPool] gave the track.
     * @property duration The length of the track, in milliseconds.
     * @property loaded If the [SoundPool] has finished decoding the track.
     * @property stream The id of the stream playing the track last, or `0` when it has not played.
     * @property pending The playback requested before the track was loaded, run once it is.
     */
    private class Sound(
        val id: Int,
        val duration: Long,
        var loaded: Boolean = false,
        var stream: Int = 0,
        var pending: (() -> Unit)? = null,
    )

    /** The playback of each playlist, by its key. */
    private val playbacks = mutableMapOf<String, Playback>()
    /** Every [Sound] the [soundPool] holds, by its id. */
    private val sounds = mutableMapOf<Int, Sound>()
    /** Scope waiting for the end of the playing sounds on [Dispatcher.Main]. */
    private val scope = CoroutineScope(context = SupervisorJob())

    /** Creates the [SoundPool] once the first WAV track is loaded. */
    private val lazySoundPool = lazy {
        val attributes = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_GAME)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .build()
        SoundPool.Builder().setMaxStreams(MAX_STREAMS).setAudioAttributes(attributes).build().apply {
            setOnLoadCompleteListener { _, id, status ->
                val sound = sounds[id] ?: return@setOnLoadCompleteListener
                if (status != 0) return@setOnLoadCompleteListener Telemetry.error(tag = TAG, message = "Unable to load sound $id with status $status")
                sound.loaded = true
                sound.pending?.invoke()
                sound.pending = null
            }
        }
    }
    /** The [SoundPool] holding the WAV tracks of every playlist. */
    private val soundPool: SoundPool by lazySoundPool

    override val available: Boolean = runCatching {
        applicationContext.packageManager.hasSystemFeature(PackageManager.FEATURE_AUDIO_OUTPUT)
    }.onFailure {
        Telemetry.error(tag = TAG, message = "Unable to check audio player availability", throwable = it)
    }.getOrDefault(defaultValue = false)

    override fun isPlaying(key: String): Boolean {
        super.isPlaying(key = key)
        val playback = playbacks[key] ?: return false
        return if (playback.sound() != null) playback.soundEnd?.isActive == true else playback.player?.isPlaying == true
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
        playback.sound()?.let {
            soundPool.resume(it.stream)
            awaitSoundEnd(key = key, playback = playback, millis = playback.soundRemaining)
        } ?: playback.player?.play()
    }

    override fun platformPause(key: String) {
        super.platformPause(key = key)
        val playback = playbacks[key] ?: return
        playback.sound()?.let {
            soundPool.pause(it.stream)
            playback.soundEnd?.cancel()
            playback.soundRemaining = (playback.soundEndsAt - SystemClock.elapsedRealtime()).coerceAtLeast(minimumValue = 0L)
        } ?: playback.player?.pause()
    }

    /** Pauses and rewinds the [ExoPlayer] instead of stopping it, as a stopped one releases what it buffered. */
    override fun platformStop(key: String) {
        super.platformStop(key = key)
        val playback = playbacks[key] ?: return
        silence(playback = playback)
        playback.player?.seekTo(0L)
        playback.index = 0
    }

    override fun platformDispose() {
        super.platformDispose()
        scope.cancel()
        playbacks.values.forEach { release(playback = it) }
        playbacks.clear()
        if (lazySoundPool.isInitialized()) soundPool.release()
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
        silence(playback = playback)
        if (trackPath.isSound()) {
            val sound = playback.sounds.getOrPut(key = trackPath) { load(trackPath = trackPath) }
            val play = {
                sound.stream = soundPool.play(sound.id, 1f, 1f, 1, 0, 1f)
                awaitSoundEnd(key = key, playback = playback, millis = sound.duration)
            }
            if (sound.loaded) play() else sound.pending = play
        } else {
            prepare(key = key, playback = playback, trackPath = trackPath)
            playback.player?.apply {
                seekTo(0L)
                if (playbackState == Player.STATE_IDLE) prepare()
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
     * Stops whatever a playback is playing: its sounds, the wait for their end and its player.
     *
     * @param playback The playback to silence.
     */
    private fun silence(playback: Playback) {
        playback.soundEnd?.cancel()
        playback.sounds.values.forEach {
            it.pending = null
            if (it.stream != 0) soundPool.stop(it.stream)
        }
        playback.player?.pause()
    }

    /**
     * Advances a playback after the time its playing sound takes to end.
     *
     * @param key The key of the playlist.
     * @param playback The playback playing the sound.
     * @param millis The time until the sound ends, in milliseconds.
     */
    private fun awaitSoundEnd(key: String, playback: Playback, millis: Long) {
        playback.soundEnd?.cancel()
        playback.soundEndsAt = SystemClock.elapsedRealtime() + millis
        playback.soundEnd = scope.launch(context = Dispatcher.Main) {
            delay(timeMillis = millis)
            if (playbacks[key] === playback) advance(key = key, playback = playback)
        }
    }

    /**
     * Makes the player of a playback hold a track and buffer it, creating the player when the playback has none.
     *
     * @param key The key of the playlist.
     * @param playback The playback to prepare.
     * @param trackPath The resource to hold.
     */
    private fun prepare(key: String, playback: Playback, trackPath: String) {
        val player = playback.player ?: ExoPlayer.Builder(applicationContext).build().apply {
            addListener(object: Player.Listener {
                override fun onPlaybackStateChanged(playbackState: Int) {
                    if (playbackState != Player.STATE_ENDED || playbacks[key] !== playback) return
                    // Rewinding buffers the track again, so the same track can be played again.
                    pause()
                    seekTo(0L)
                    advance(key = key, playback = playback)
                }
            })
        }.also { playback.player = it }
        if (playback.track == trackPath) return
        playback.track = trackPath
        // The `asset:///` URI scheme maps playlist entries to files bundled in the `assets/` folder.
        player.setMediaItem(MediaItem.fromUri("asset:///$trackPath".toUri()))
        player.prepare()
    }

    /**
     * Hands a WAV track bundled in the `assets/` folder to the [SoundPool], which decodes it in the background.
     *
     * @param trackPath The resource to decode.
     * @return The [Sound] of the track.
     */
    private fun load(trackPath: String): Sound = applicationContext.assets.openFd(trackPath).use { descriptor ->
        val retriever = MediaMetadataRetriever()
        val duration = try {
            retriever.setDataSource(descriptor.fileDescriptor, descriptor.startOffset, descriptor.length)
            retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
        } finally {
            retriever.release()
        }
        Sound(id = soundPool.load(descriptor, 1), duration = duration).also { sounds[it.id] = it }
    }

    /**
     * Stops a playback and releases its sounds and its player.
     *
     * @param playback The playback to release.
     */
    private fun release(playback: Playback) {
        silence(playback = playback)
        playback.sounds.values.forEach {
            soundPool.unload(it.id)
            sounds.remove(key = it.id)
        }
        playback.sounds.clear()
        playback.player?.release()
        playback.player = null
    }

    companion object {
        private const val TAG = "AndroidAudioPlayer"
        /** The extension of the tracks that play as a [Sound]. */
        private const val SOUND_EXTENSION = ".wav"
        /** The sounds the [SoundPool] can play at the same time. */
        private const val MAX_STREAMS = 8
    }
}

internal actual fun createAudioPlayer(): AudioPlayer = AndroidAudioPlayer()
