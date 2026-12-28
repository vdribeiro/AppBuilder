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
import com.app.builder.core.coroutine.Dispatcher
import com.app.builder.core.telemetry.Telemetry

/** Music player intended to be extended by platform-specific implementations. */
open class MusicPlayer {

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
     * A playlist set in the [MusicPlayer].
     *
     * @property tracks The resources to play, in playback order.
     * @property state The state of its playback.
     * @property index The index in [tracks] of the track playing or paused, or `null` when idle.
     */
    data class Playlist(
        val tracks: List<String>,
        val state: State = State.Idle,
        val index: Int? = null,
    )

    /** If the music player is available on this device. */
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
                .map { it.audio }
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
     * @param shuffle If true, randomizes the playback order.
     */
    fun setPlaylist(key: String, playlist: List<String>?, shuffle: Boolean = false) {
        runCatching {
            if (!available) return
            val tracks = if (shuffle) playlist?.shuffled() else playlist
            _playlists.update { if (tracks == null) it - key else it + (key to Playlist(tracks = tracks)) }
            platformSetPlaylist(key = key, tracks = tracks)
        }.onFailure {
            Telemetry.error(tag = TAG, message = "Unable to set playlist $key", throwable = it)
        }
    }

    /**
     * Plays the playlist of a key: resumes it when it is paused, otherwise starts it from the beginning. Transitions to [State.Playing].
     *
     * @param key The key of the playlist.
     * @param loop If true, repeats the playlist indefinitely. Not applied when resuming.
     */
    fun play(key: String, loop: Boolean = false) {
        runCatching {
            if (!ClientFlags.value.audio || !available) return@runCatching stop()
            val playlist = playlists.value[key]?.takeIf { it.tracks.isNotEmpty() } ?: return
            when (playlist.state) {
                State.Paused -> {
                    platformResume(key = key)
                    update(key = key) { it.copy(state = State.Playing) }
                }

                State.Idle,
                State.Playing -> {
                    platformPlay(key = key, tracks = playlist.tracks, loop = loop)
                    update(key = key) { it.copy(state = State.Playing, index = 0) }
                }
            }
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
            if (!ClientFlags.value.audio || !available) return@runCatching stop()
            if (playlists.value[key]?.state != State.Playing) return
            platformPause(key = key)
            update(key = key) { it.copy(state = State.Paused) }
        }.onFailure {
            Telemetry.error(tag = TAG, message = "Error pausing playback of $key", throwable = it)
            stop(key = key)
        }
    }

    /**
     * Moves the playlist of a key to its next track when it is playing or paused, going from the last track to the first.
     *
     * @param key The key of the playlist.
     */
    fun next(key: String) {
        skip(key = key, offset = 1)
    }

    /**
     * Moves the playlist of a key to its previous track when it is playing or paused, going from the first track to the last.
     *
     * @param key The key of the playlist.
     */
    fun previous(key: String) {
        skip(key = key, offset = -1)
    }

    /**
     * Moves the playlist of a key by a number of tracks when it is playing or paused, keeping its state.
     *
     * @param key The key of the playlist.
     * @param offset The number of tracks to move by, negative to move back.
     */
    private fun skip(key: String, offset: Int) {
        runCatching {
            if (!ClientFlags.value.audio || !available) return@runCatching stop()
            val playlist = playlists.value[key] ?: return
            val index = (playlist.index ?: return).plus(other = offset).mod(other = playlist.tracks.size)
            platformSkip(key = key, index = index, playing = playlist.state == State.Playing)
            update(key = key) { it.copy(index = index) }
        }.onFailure {
            Telemetry.error(tag = TAG, message = "Error skipping track of $key", throwable = it)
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
        update(key = key) { it.copy(state = State.Idle, index = null) }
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
            Telemetry.error(tag = TAG, message = "Error disposing music player", throwable = it)
        }
    }

    /**
     * Transitions the playlist of a key to [State.Idle] once its playback reaches the end.
     *
     * @param key The key of the playlist.
     */
    protected fun onPlaylistEnded(key: String) {
        update(key = key) { it.copy(state = State.Idle, index = null) }
    }

    /**
     * Sets the track the playlist of a key moved to, unless the playlist is idle.
     *
     * @param key The key of the playlist.
     * @param index The index of the track in the playback order.
     */
    protected fun onTrackChanged(key: String, index: Int) {
        update(key = key) { if (it.state == State.Idle) it else it.copy(index = index) }
    }

    /**
     * Replaces the playlist of a key, if the key has one.
     *
     * @param key The key of the playlist.
     * @param transform Makes the new playlist out of the current one.
     */
    private fun update(key: String, transform: (Playlist) -> Playlist) {
        _playlists.update { playlists -> playlists[key]?.let { playlists + (key to transform(it)) } ?: playlists }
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
     * Moves the playlist of a key to the beginning of a track.
     *
     * @param key The key of the playlist.
     * @param index The index of the track in the playback order.
     * @param playing If true, plays the track, otherwise holds it paused.
     */
    protected open fun platformSkip(key: String, index: Int, playing: Boolean) {}

    /**
     * Stops the playlist of a key and keeps it prepared.
     *
     * @param key The key of the playlist.
     */
    protected open fun platformStop(key: String) {}

    /** Release platform resources. */
    protected open fun platformDispose() {}

    companion object {
        private const val TAG = "MusicPlayer"

        /**
         * Creates an [MusicPlayer].
         *
         * @return [MusicPlayer] instance.
         */
        internal fun create(): MusicPlayer = runCatching {
            createMusicPlayer().also { Telemetry.info(tag = TAG, message = "Music Player created") }
        }.onFailure {
            Telemetry.error(tag = TAG, message = "Unable to create the Music Player and returning a no-op player", throwable = it)
        }.getOrDefault(defaultValue = MusicPlayer())
    }
}

/**
 * Creates a platform-specific [MusicPlayer].
 *
 * @return A new instance of [MusicPlayer].
 */
internal expect fun createMusicPlayer(): MusicPlayer
