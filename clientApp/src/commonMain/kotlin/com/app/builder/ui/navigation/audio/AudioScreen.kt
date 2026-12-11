package com.app.builder.ui.navigation.audio

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.PreviewLightDark
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.app.builder.core.media.MusicPlayer
import com.app.builder.data.resource.AudioResource
import com.app.builder.ui.LocalMusicPlayer
import com.app.builder.ui.LocalSoundEffects
import com.app.builder.ui.Preview
import com.app.builder.ui.component.actionbar.ActionBar
import com.app.builder.ui.component.navigation.Navigation
import com.app.builder.ui.component.navigation.NavigationRoute
import com.app.builder.ui.component.session.SessionState
import com.app.builder.ui.core.button.Button
import com.app.builder.ui.core.button.ButtonStyle
import com.app.builder.ui.core.button.Checkbox
import com.app.builder.ui.core.button.Switch
import com.app.builder.ui.core.list.LazyColumn
import com.app.builder.ui.core.text.Text
import com.app.builder.ui.getTranslation
import com.app.builder.ui.media.rememberSound
import com.app.builder.ui.navigation.LocalRouter
import com.app.builder.ui.navigation.authenticatedScreen
import com.app.builder.ui.screen.Screen
import com.app.builder.ui.store.Store
import com.app.builder.ui.store.previewStore

/**
 * The Audio Screen, playing the music tracks as a playlist of the music player and each sound with the sound effects.
 *
 * @param sessionStore The session store shared by every screen.
 */
@Composable
fun AudioScreen(
    sessionStore: Store<SessionState, Unit>,
) {
    val musicPlayer = LocalMusicPlayer.current
    val soundEffects = LocalSoundEffects.current
    val router = LocalRouter.current

    val playlists by musicPlayer.playlists.collectAsStateWithLifecycle()
    val playlist = playlists[PLAYLIST]
    val state = playlist?.state ?: MusicPlayer.State.Idle
    val loaded = playlist?.tracks.orEmpty().mapNotNull { path -> AudioResource.music.find { it.path == path } }

    var selected by remember { mutableStateOf(value = emptySet<AudioResource>()) }
    var loop by remember { mutableStateOf(value = true) }
    var shuffle by remember { mutableStateOf(value = false) }
    val playSounds = AudioResource.sounds.map { rememberSound(soundEffects = soundEffects, sound = it.path) }

    Screen(
        onBackClick = { router.back(fallback = authenticatedScreen) },
        topBar = { ActionBar(sessionStore = sessionStore) },
        bottomBar = { Navigation(sessionStore = sessionStore, selected = NavigationRoute.AUDIO) },
    ) {
        if (!musicPlayer.available && !soundEffects.available) {
            Text(modifier = Modifier.align(alignment = Alignment.Center), text = getTranslation(key = "audio_not_supported"))
            return@Screen
        }

        LazyColumn(
            modifier = Modifier
                .testTag(tag = "audio_list")
                .fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(space = 8.dp)
        ) {
            if (musicPlayer.available) {
                item { Text(text = getTranslation(key = "audio_music")) }

                item {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(space = 8.dp)
                    ) {
                        Column(modifier = Modifier.weight(weight = 1f)) {
                            Text(text = getTranslation(key = "audio_tracks"))
                            AudioResource.music.forEachIndexed { index, track ->
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(space = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Checkbox(
                                        modifier = Modifier.testTag(tag = "audio_track_$index"),
                                        checked = track in selected,
                                        onCheckedChange = { checked -> selected = if (checked) selected + track else selected - track }
                                    )
                                    Text(text = track.label())
                                }
                            }
                        }
                        Column(
                            modifier = Modifier.weight(weight = 1f),
                            verticalArrangement = Arrangement.spacedBy(space = 8.dp)
                        ) {
                            Text(text = getTranslation(key = "audio_playlist"))
                            if (loaded.isEmpty()) Text(text = getTranslation(key = "audio_playlist_empty"))
                            loaded.forEachIndexed { index, track ->
                                val current = index == playlist?.index
                                Text(
                                    modifier = Modifier.semantics { this.selected = current },
                                    text = track.label(),
                                    fontWeight = if (current) FontWeight.Bold else null
                                )
                            }
                        }
                    }
                }

                item {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(space = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(text = getTranslation(key = "audio_loop"))
                        Switch(checked = loop, onCheckedChange = { loop = it })
                        Text(text = getTranslation(key = "audio_shuffle"))
                        Switch(checked = shuffle, onCheckedChange = { shuffle = it })
                    }
                }

                item {
                    Button(
                        modifier = Modifier.fillMaxWidth(),
                        style = ButtonStyle.FILLED,
                        text = getTranslation(key = "audio_set_playlist"),
                        enabled = selected.isNotEmpty(),
                    ) {
                        musicPlayer.setPlaylist(
                            key = PLAYLIST,
                            playlist = AudioResource.music.filter { it in selected }.map { it.path },
                            shuffle = shuffle,
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(space = 8.dp)
                    ) {
                        Button(
                            modifier = Modifier.weight(weight = 1f),
                            style = ButtonStyle.FILLED,
                            text = getTranslation(key = "audio_play"),
                            enabled = state != MusicPlayer.State.Playing,
                        ) {
                            musicPlayer.play(key = PLAYLIST, loop = loop)
                        }
                        Button(
                            modifier = Modifier.weight(weight = 1f),
                            style = ButtonStyle.FILLED,
                            text = getTranslation(key = "audio_pause"),
                            enabled = state == MusicPlayer.State.Playing,
                        ) {
                            musicPlayer.pause(key = PLAYLIST)
                        }
                        Button(
                            modifier = Modifier.weight(weight = 1f),
                            style = ButtonStyle.FILLED,
                            text = getTranslation(key = "audio_stop"),
                            enabled = state != MusicPlayer.State.Idle,
                        ) {
                            musicPlayer.stop(key = PLAYLIST)
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(space = 8.dp)
                    ) {
                        Button(
                            modifier = Modifier.weight(weight = 1f),
                            style = ButtonStyle.FILLED,
                            text = getTranslation(key = "audio_previous"),
                            enabled = state != MusicPlayer.State.Idle,
                        ) {
                            musicPlayer.previous(key = PLAYLIST)
                        }
                        Button(
                            modifier = Modifier.weight(weight = 1f),
                            style = ButtonStyle.FILLED,
                            text = getTranslation(key = "audio_next"),
                            enabled = state != MusicPlayer.State.Idle,
                        ) {
                            musicPlayer.next(key = PLAYLIST)
                        }
                    }
                }
            }

            if (soundEffects.available) {
                item { Text(text = getTranslation(key = "audio_sounds")) }

                AudioResource.sounds.indices.chunked(size = SOUNDS_PER_ROW).forEach { row ->
                    item {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(space = 8.dp)
                        ) {
                            row.forEach { index ->
                                Button(
                                    modifier = Modifier.weight(weight = 1f),
                                    text = AudioResource.sounds[index].label(),
                                ) {
                                    playSounds[index]()
                                }
                            }
                            repeat(times = SOUNDS_PER_ROW - row.size) { Spacer(modifier = Modifier.weight(weight = 1f)) }
                        }
                    }
                }
            }
        }
    }
}

/**
 * Makes the name shown for an audio resource out of its file name.
 *
 * @return The file name without its extension, with spaces for underscores and its first letter in upper case.
 */
private fun AudioResource.label(): String = path
    .substringAfterLast(delimiter = '/')
    .substringBeforeLast(delimiter = '.')
    .replace(oldValue = "_", newValue = " ")
    .replaceFirstChar { it.uppercase() }

/** The key of the playlist the Audio Screen sets in the music player. */
private const val PLAYLIST = "audio_screen"
/** The sound buttons shown side by side. */
private const val SOUNDS_PER_ROW = 3

@PreviewLightDark
@Composable
private fun AudioScreenPreview() = Preview {
    AudioScreen(
        sessionStore = previewStore(initialState = SessionState()),
    )
}
