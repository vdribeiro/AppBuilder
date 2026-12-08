package com.app.builder.core.media

import kotlinx.browser.document
import org.w3c.dom.HTMLAudioElement
import com.app.builder.test.ExcludeFromTesting

/** Web [AudioPlayer] implementation where the file type of a track decides how it plays: a WAV track from memory as a Web Audio sound, any other track with an [HTMLAudioElement]. */
@ExcludeFromTesting
internal class WebAudioPlayer: AudioPlayer() {

    /**
     * The playback of one playlist.
     *
     * @property tracks The resources to play, in playback order.
     * @property loop If true, repeats the playlist indefinitely.
     * @property index Index of the currently active track.
     * @property sounds The Web Audio sounds of the WAV tracks of the playlist, by their resource.
     * @property track The resource [player] holds.
     * @property player The [HTMLAudioElement] instance reused across the tracks that are not WAV. `preload = "auto"` hints to the browser to buffer the track proactively.
     */
    private class Playback(
        var tracks: List<String>,
        var loop: Boolean = false,
        var index: Int = 0,
        val sounds: MutableMap<String, JsAny> = mutableMapOf(),
        var track: String? = null,
        val player: HTMLAudioElement = (document.createElement(localName = "audio") as HTMLAudioElement).apply { preload = "auto" },
    )

    /** The playback of each playlist, by its key. */
    private val playbacks = mutableMapOf<String, Playback>()

    override val available: Boolean = true

    override fun isPlaying(key: String): Boolean {
        super.isPlaying(key = key)
        val playback = playbacks[key] ?: return false
        return playback.sound()?.let { isSoundPlaying(sound = it) } ?: (!playback.player.paused && !playback.player.ended)
    }

    override fun platformSetPlaylist(key: String, tracks: List<String>?) {
        super.platformSetPlaylist(key = key, tracks = tracks)
        playbacks.remove(key = key)?.let { release(playback = it) }
        if (tracks.isNullOrEmpty()) return
        playbacks[key] = create(key = key, tracks = tracks).also { playback ->
            tracks.filter { it.isSound() }.forEach { playback.sounds.getOrPut(key = it) { load(key = key, playback = playback, trackPath = it) } }
            tracks.firstOrNull { !it.isSound() }?.let { prepare(playback = playback, trackPath = it) }
        }
    }

    override fun platformPlay(key: String, tracks: List<String>, loop: Boolean) {
        super.platformPlay(key = key, tracks = tracks, loop = loop)
        val playback = playbacks.getOrPut(key = key) { create(key = key, tracks = tracks) }
        playback.tracks = tracks
        playback.loop = loop
        start(key = key, playback = playback, index = 0)
    }

    override fun platformResume(key: String) {
        super.platformResume(key = key)
        val playback = playbacks[key] ?: return
        playback.sound()?.let { resumeSound(sound = it) } ?: playback.player.play()
    }

    override fun platformPause(key: String) {
        super.platformPause(key = key)
        val playback = playbacks[key] ?: return
        playback.sound()?.let { pauseSound(sound = it) } ?: playback.player.pause()
    }

    override fun platformStop(key: String) {
        super.platformStop(key = key)
        val playback = playbacks[key] ?: return
        silence(playback = playback)
        playback.player.currentTime = 0.0
        playback.index = 0
    }

    override fun platformDispose() {
        super.platformDispose()
        playbacks.values.forEach { release(playback = it) }
        playbacks.clear()
    }

    /**
     * Checks if a track plays as a Web Audio sound, which is decided by its file type.
     *
     * @return `true` for a WAV track, `false` otherwise.
     */
    private fun String.isSound(): Boolean = endsWith(suffix = SOUND_EXTENSION, ignoreCase = true)

    /**
     * Gets the Web Audio sound of the currently active track of a playback.
     *
     * @return The sound, or `null` when the track is not a WAV track.
     */
    private fun Playback.sound(): JsAny? = tracks.getOrNull(index = index)?.let { sounds[it] }

    /**
     * Creates the playback of a playlist, advancing to the next track whenever its element ends one.
     *
     * @param key The key of the playlist.
     * @param tracks The resources to play, in playback order.
     * @return The new [Playback].
     */
    private fun create(key: String, tracks: List<String>): Playback = Playback(tracks = tracks).also { playback ->
        playback.player.onended = { advance(key = key, playback = playback) }
    }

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
            playSound(sound = playback.sounds.getOrPut(key = trackPath) { load(key = key, playback = playback, trackPath = trackPath) })
        } else {
            prepare(playback = playback, trackPath = trackPath)
            playback.player.apply {
                currentTime = 0.0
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
            playback.player.currentTime = 0.0
            onPlaylistEnded(key = key)
        } else {
            start(key = key, playback = playback, index = nextIndex % playback.tracks.size)
        }
    }

    /**
     * Stops the sounds of a playback and pauses its element.
     *
     * @param playback The playback to silence.
     */
    private fun silence(playback: Playback) {
        playback.sounds.values.forEach { stopSound(sound = it) }
        playback.player.pause()
    }

    /**
     * Makes the element of a playback hold a track and buffer it.
     *
     * @param playback The playback to prepare.
     * @param trackPath The resource to hold.
     */
    private fun prepare(playback: Playback, trackPath: String) {
        if (playback.track == trackPath) return
        playback.track = trackPath
        playback.player.apply {
            src = trackPath
            load()
        }
    }

    /**
     * Fetches and decodes a WAV track into a Web Audio sound that advances the playback when it ends.
     *
     * @param key The key of the playlist.
     * @param playback The playback the sound belongs to.
     * @param trackPath The resource to decode.
     * @return The sound.
     */
    private fun load(key: String, playback: Playback, trackPath: String): JsAny = createSound(url = trackPath) { advance(key = key, playback = playback) }

    /**
     * Stops a playback and detaches its end-of-track handler.
     *
     * @param playback The playback to release.
     */
    private fun release(playback: Playback) {
        playback.sounds.values.forEach { stopSound(sound = it) }
        playback.sounds.clear()
        // Pausing and setting currentTime may not stop buffering.
        // We need to remove 'src' and call load() to abort any pending network request and reset the element to an idle state.
        playback.player.apply {
            onended = null
            pause()
            removeAttribute(qualifiedName = "src")
            load()
        }
    }

    companion object {
        /** The extension of the tracks that play as a Web Audio sound. */
        private const val SOUND_EXTENSION = ".wav"
    }
}

/**
 * Creates a Web Audio sound: fetches and decodes a track into an audio buffer held in memory, played through one audio context shared by every sound.
 * A playback requested before the track is decoded starts once it is.
 *
 * @param url The URL of the track.
 * @param onEnd Callback invoked when the sound plays to its end.
 * @return The sound, to hand to the other sound functions.
 */
@JsFun(
    code = """
        (url, onEnd) => {
            const context = (globalThis.appBuilderAudioContext ??= new AudioContext());
            const sound = { buffer: null, source: null, startedAt: 0, offset: 0, pending: null };
            sound.halt = () => {
                if (!sound.source) return;
                sound.source.onended = null;
                sound.source.stop();
                sound.source = null;
            };
            sound.play = (offset) => {
                sound.halt();
                if (!sound.buffer) { sound.pending = offset; return; }
                if (context.state === 'suspended') context.resume();
                const source = context.createBufferSource();
                source.buffer = sound.buffer;
                source.connect(context.destination);
                source.onended = () => {
                    if (sound.source !== source) return;
                    sound.source = null;
                    sound.offset = 0;
                    onEnd();
                };
                sound.source = source;
                sound.offset = offset;
                sound.startedAt = context.currentTime - offset;
                source.start(0, offset);
            };
            sound.pause = () => {
                if (sound.source) sound.offset = context.currentTime - sound.startedAt;
                else if (sound.pending !== null) sound.offset = sound.pending;
                sound.pending = null;
                sound.halt();
            };
            sound.stop = () => {
                sound.pending = null;
                sound.offset = 0;
                sound.halt();
            };
            fetch(url)
                .then((response) => response.arrayBuffer())
                .then((data) => context.decodeAudioData(data))
                .then((buffer) => {
                    sound.buffer = buffer;
                    if (sound.pending === null) return;
                    const offset = sound.pending;
                    sound.pending = null;
                    sound.play(offset);
                })
                .catch((error) => console.error('Unable to load sound ' + url, error));
            return sound;
        }
    """
)
private external fun createSound(url: String, onEnd: () -> Unit): JsAny

/**
 * Plays a Web Audio sound from its beginning.
 *
 * @param sound The sound to play.
 */
@JsFun(code = "(sound) => sound.play(0)")
private external fun playSound(sound: JsAny)

/**
 * Plays a paused Web Audio sound from where it was paused.
 *
 * @param sound The sound to resume.
 */
@JsFun(code = "(sound) => sound.play(sound.offset)")
private external fun resumeSound(sound: JsAny)

/**
 * Pauses a Web Audio sound, keeping where it was.
 *
 * @param sound The sound to pause.
 */
@JsFun(code = "(sound) => sound.pause()")
private external fun pauseSound(sound: JsAny)

/**
 * Stops a Web Audio sound and rewinds it.
 *
 * @param sound The sound to stop.
 */
@JsFun(code = "(sound) => sound.stop()")
private external fun stopSound(sound: JsAny)

/**
 * Checks if a Web Audio sound is playing.
 *
 * @param sound The sound to check.
 * @return `true` if playing, `false` otherwise.
 */
@JsFun(code = "(sound) => sound.source !== null")
private external fun isSoundPlaying(sound: JsAny): Boolean

internal actual fun createAudioPlayer(): AudioPlayer = WebAudioPlayer()
