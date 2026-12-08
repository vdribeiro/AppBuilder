package com.app.builder.core.media

import android.content.pm.PackageManager
import androidx.core.net.toUri
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import com.app.builder.applicationContext
import com.app.builder.core.telemetry.Telemetry
import com.app.builder.test.ExcludeFromTesting

/** Android [MusicPlayer] implementation backed by one Media3 [ExoPlayer] per playlist. */
@ExcludeFromTesting
internal class AndroidMusicPlayer: MusicPlayer() {

    /**
     * The playback of one playlist.
     *
     * @property tracks The resources [player] holds, in playback order.
     * @property player The ExoPlayer instance.
     */
    private class Playback(var tracks: List<String>, val player: ExoPlayer)

    /** The playback of each playlist, by its key. */
    private val playbacks = mutableMapOf<String, Playback>()

    override val available: Boolean = runCatching {
        applicationContext.packageManager.hasSystemFeature(PackageManager.FEATURE_AUDIO_OUTPUT)
    }.onFailure {
        Telemetry.error(tag = TAG, message = "Unable to check music player availability", throwable = it)
    }.getOrDefault(defaultValue = false)

    override fun isPlaying(key: String): Boolean {
        super.isPlaying(key = key)
        return playbacks[key]?.player?.isPlaying == true
    }

    override fun platformSetPlaylist(key: String, tracks: List<String>?) {
        super.platformSetPlaylist(key = key, tracks = tracks)
        playbacks.remove(key = key)?.player?.release()
        if (tracks.isNullOrEmpty()) return
        playbacks[key] = prepare(key = key, tracks = tracks)
    }

    override fun platformPlay(key: String, tracks: List<String>, loop: Boolean) {
        super.platformPlay(key = key, tracks = tracks, loop = loop)
        val playback = playbacks.getOrPut(key = key) { prepare(key = key, tracks = tracks) }
        playback.player.apply {
            if (playback.tracks != tracks) {
                playback.tracks = tracks
                setMediaItems(tracks.toMediaItems())
            }
            repeatMode = if (loop) Player.REPEAT_MODE_ALL else Player.REPEAT_MODE_OFF
            seekTo(0, 0L)
            if (playbackState == Player.STATE_IDLE) prepare()
            play()
        }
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
        playbacks[key]?.player?.seekTo(index, 0L)
    }

    /** Pauses and rewinds instead of stopping, as a stopped [ExoPlayer] releases what it buffered. */
    override fun platformStop(key: String) {
        super.platformStop(key = key)
        playbacks[key]?.player?.apply {
            pause()
            seekTo(0, 0L)
        }
    }

    override fun platformDispose() {
        super.platformDispose()
        playbacks.values.forEach { it.player.release() }
        playbacks.clear()
    }

    /**
     * Creates the playback of a playlist with its tracks buffered.
     *
     * @param key The key of the playlist.
     * @param tracks The resources to play, in playback order.
     * @return The prepared [Playback].
     */
    private fun prepare(key: String, tracks: List<String>): Playback {
        val player = ExoPlayer.Builder(applicationContext).build().apply {
            setMediaItems(tracks.toMediaItems())
            addListener(object: Player.Listener {
                override fun onPlaybackStateChanged(playbackState: Int) {
                    if (playbackState != Player.STATE_ENDED) return
                    // Rewinding buffers the first track again for the next playback.
                    pause()
                    seekTo(0, 0L)
                    onPlaylistEnded(key = key)
                }

                override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                    onTrackChanged(key = key, index = currentMediaItemIndex)
                }
            })
            prepare()
        }
        return Playback(tracks = tracks, player = player)
    }

    /**
     * Maps playlist entries to media items.
     *
     * @return The [MediaItem] of each entry.
     */
    // The `asset:///` URI scheme maps playlist entries to files bundled in the `assets/` folder.
    private fun List<String>.toMediaItems(): List<MediaItem> = map { MediaItem.fromUri("asset:///$it".toUri()) }

    companion object {
        private const val TAG = "AndroidMusicPlayer"
    }
}

internal actual fun createMusicPlayer(): MusicPlayer = AndroidMusicPlayer()
