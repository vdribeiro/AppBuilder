package com.app.builder.ui.component.game

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import com.app.builder.data.resource.AudioResource
import com.app.builder.ui.LocalAudioPlayer

/** The notes of a rising scale of nine notes, lowest first. */
internal val gameNotes = listOf(
    AudioResource.Note0, AudioResource.Note1, AudioResource.Note2,
    AudioResource.Note3, AudioResource.Note4, AudioResource.Note5,
    AudioResource.Note6, AudioResource.Note7, AudioResource.Note8,
)

/**
 * Sets a sound as a playlist of the audio player while in the composition, removing it when leaving.
 *
 * @param key The key of the playlist, unique to the caller.
 * @param sound The sound to play.
 * @return Plays the sound from its beginning.
 */
@Composable
internal fun rememberGameSound(key: String, sound: AudioResource): () -> Unit {
    val audioPlayer = LocalAudioPlayer.current

    DisposableEffect(key1 = audioPlayer, key2 = key) {
        audioPlayer.setPlaylist(key = key, playlist = listOf(sound.path))
        onDispose { audioPlayer.setPlaylist(key = key, playlist = null) }
    }

    return remember(key1 = audioPlayer, key2 = key) { { audioPlayer.play(key = key) } }
}
