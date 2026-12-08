package com.app.builder.core.media

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import com.app.builder.core.config.ClientFlags
import com.app.builder.core.flow.Dispatcher
import com.app.builder.core.telemetry.Telemetry

/** Audio player intended to be extended by platform-specific implementations. */
open class AudioPlayer {

    /** Observable state of audio playback. */
    sealed interface State {
        /** No active playlist. */
        data object Idle: State
        /** Playback is active. */
        data object Playing: State
        /** Playback is paused. */
        data object Paused: State
    }

    /**
     * A playlist set in the [AudioPlayer].
     *
     * @property tracks The resources to play.
     * @property state The state of its playback.
     */
    data class Playlist(
        val tracks: List<String>,
        val state: State = State.Idle
    )

    /** If the audio player is available on this device. */
    open val available: Boolean = false

    /** Backing state for [playlists]. */
    private val _playlists: MutableStateFlow<Map<String, Playlist>> = MutableStateFlow(value = emptyMap())
    /** The playlists set in the player, by their key. */
    val playlists: StateFlow<Map<String, Playlist>> = _playlists.asStateFlow()

    /** Scope observing the client feature flag. */
    private val scope = CoroutineScope(context = SupervisorJob())

    init {
        scope.launch(context = Dispatcher.Main) {
            ClientFlags.flow
                .map { it.music }
                .distinctUntilChanged()
                .filter { !it }
                .collect { if (playlists.value.values.any { it.state != State.Idle }) stop() }
        }
    }

    /**
     * Sets the playlist of a key and prepares it for playback, replacing the one the key had.
     *
     * @param key The key of the playlist.
     * @param playlist The resources to play, or `null` to remove the playlist of the key.
     */
    fun setPlaylist(key: String, playlist: List<String>?) {
        runCatching {
            if (!available) return
            _playlists.update { if (playlist == null) it - key else it + (key to Playlist(tracks = playlist)) }
            platformSetPlaylist(key = key, tracks = playlist)
        }.onFailure {
            Telemetry.error(tag = TAG, message = "Unable to set playlist $key", throwable = it)
        }
    }

    /**
     * Plays the playlist of a key: resumes it when it is paused, otherwise starts it from the beginning. Transitions to [State.Playing].
     *
     * @param key The key of the playlist.
     * @param loop If true, repeats the playlist indefinitely. Not applied when resuming.
     * @param shuffle If true, randomizes the playback order. Not applied when resuming.
     */
    fun play(key: String, loop: Boolean = false, shuffle: Boolean = false) {
        runCatching {
            if (!ClientFlags.value.music || !available) return@runCatching stop()
            val playlist = playlists.value[key]?.takeIf { it.tracks.isNotEmpty() } ?: return
            when (playlist.state) {
                State.Paused -> platformResume(key = key)
                State.Idle,
                State.Playing -> platformPlay(key = key, tracks = if (shuffle) playlist.tracks.shuffled() else playlist.tracks, loop = loop)
            }
            setState(key = key, state = State.Playing)
        }.onFailure {
            Telemetry.error(tag = TAG, message = "Error starting playback of $key", throwable = it)
            stop(key = key)
        }
    }

    /**
     * Pauses the playlist of a key when it is playing.
     *
     * @param key The key of the playlist.
     */
    fun pause(key: String) {
        runCatching {
            if (!ClientFlags.value.music || !available) return@runCatching stop()
            if (playlists.value[key]?.state != State.Playing) return
            platformPause(key = key)
            setState(key = key, state = State.Paused)
        }.onFailure {
            Telemetry.error(tag = TAG, message = "Error pausing playback of $key", throwable = it)
            stop(key = key)
        }
    }

    /**
     * Stops the playlist of a key, keeping it set.
     *
     * @param key The key of the playlist.
     */
    fun stop(key: String) {
        if (key !in playlists.value) return
        runCatching {
            platformStop(key = key)
        }.onFailure {
            Telemetry.error(tag = TAG, message = "Error stopping playback of $key", throwable = it)
        }
        setState(key = key, state = State.Idle)
    }

    /** Stops every playlist, keeping them set. */
    fun stop() {
        playlists.value.keys.forEach { stop(key = it) }
    }

    /** Stops playback, removes every playlist and releases platform resources. */
    fun dispose() {
        scope.cancel()
        stop()
        _playlists.update { emptyMap() }
        runCatching {
            platformDispose()
        }.onFailure {
            Telemetry.error(tag = TAG, message = "Error disposing audio player", throwable = it)
        }
    }

    /**
     * Transitions the playlist of a key to [State.Idle] once its playback reaches the end.
     *
     * @param key The key of the playlist.
     */
    protected fun onPlaylistEnded(key: String) {
        setState(key = key, state = State.Idle)
    }

    /**
     * Sets the state of the playlist of a key, if the key has one.
     *
     * @param key The key of the playlist.
     * @param state The new state.
     */
    private fun setState(key: String, state: State) {
        _playlists.update { playlists -> playlists[key]?.let { playlists + (key to it.copy(state = state)) } ?: playlists }
    }

    /**
     * Checks if the playlist of a key is actively playing.
     *
     * @param key The key of the playlist.
     * @return `true` if playing, `false` otherwise.
     */
    protected open fun isPlaying(key: String): Boolean = false

    /**
     * Releases what the key had and prepares the first track of its new playlist.
     *
     * @param key The key of the playlist.
     * @param tracks The resources to play, or `null` when the playlist is removed.
     */
    protected open fun platformSetPlaylist(key: String, tracks: List<String>?) {}

    /**
     * Plays the playlist of a key from the beginning.
     *
     * @param key The key of the playlist.
     * @param tracks The resources to play, in playback order.
     * @param loop If true, repeats the playlist indefinitely.
     */
    protected open fun platformPlay(key: String, tracks: List<String>, loop: Boolean) {}

    /**
     * Resumes the paused playlist of a key.
     *
     * @param key The key of the playlist.
     */
    protected open fun platformResume(key: String) {}

    /**
     * Pauses the playlist of a key.
     *
     * @param key The key of the playlist.
     */
    protected open fun platformPause(key: String) {}

    /**
     * Stops the playlist of a key and keeps it prepared.
     *
     * @param key The key of the playlist.
     */
    protected open fun platformStop(key: String) {}

    /** Release platform resources. */
    protected open fun platformDispose() {}

    companion object {
        private const val TAG = "AudioPlayer"

        /**
         * Creates an [AudioPlayer].
         *
         * @return [AudioPlayer] instance.
         */
        internal fun create(): AudioPlayer = runCatching {
            createAudioPlayer().also { Telemetry.info(tag = TAG, message = "Audio Player created") }
        }.onFailure {
            Telemetry.error(tag = TAG, message = "Unable to create the Audio Player and returning a no-op player", throwable = it)
        }.getOrDefault(defaultValue = AudioPlayer())
    }
}

/**
 * Creates a platform-specific [AudioPlayer].
 *
 * @return A new instance of [AudioPlayer].
 */
internal expect fun createAudioPlayer(): AudioPlayer
