package com.app.builder.ui.media

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.app.builder.core.media.MusicPlayer
import com.app.builder.ui.lifecycle.Register

/**
 * Creates and remembers an [MusicPlayer] with a registered lifecycle.
 *
 * @return [MusicPlayer] instance.
 */
@Composable
fun rememberMusicPlayer(): MusicPlayer = remember { MusicPlayer.create() }.also { RegisterMusicPlayerLifecycle(musicPlayer = it) }

/**
 * Registers a lifecycle callback for audio playback to pause the playing playlists when the app is in the background and resume them when the app is in the foreground.
 *
 * @param musicPlayer to register lifecycle.
 */
@Composable
private fun RegisterMusicPlayerLifecycle(musicPlayer: MusicPlayer) {
    var playing by remember { mutableStateOf(value = setOf<String>()) }
    Register(
        musicPlayer,
        onBackground = {
            playing = musicPlayer.playlists.value.filterValues { it.state == MusicPlayer.State.Playing }.keys
            playing.forEach { musicPlayer.pause(key = it) }
        },
        onForeground = {
            playing.forEach { musicPlayer.play(key = it) }
            playing = setOf()
        },
        onDispose = {
            musicPlayer.dispose()
        }
    )
}
