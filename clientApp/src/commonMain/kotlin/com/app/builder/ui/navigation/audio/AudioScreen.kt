package com.app.builder.ui.navigation.audio

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.PreviewLightDark
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.app.builder.core.media.MusicPlayer
import com.app.builder.data.resource.AudioResource
import com.app.builder.data.resource.AudioResource.Chime
import com.app.builder.data.resource.AudioResource.Drone
import com.app.builder.data.resource.AudioResource.Ping
import com.app.builder.data.resource.AudioResource.Pulse
import com.app.builder.ui.LocalMusicPlayer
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
import com.app.builder.ui.navigation.LocalRouter
import com.app.builder.ui.navigation.Router
import com.app.builder.ui.navigation.Screen
import com.app.builder.ui.screen.Screen
import com.app.builder.ui.store.Store
import com.app.builder.ui.store.previewStore

/**
 * The Audio Screen.
 *
 * @param sessionStore The session store shared by every screen.
 */
@Composable
fun AudioScreen(
    sessionStore: Store<SessionState, Unit>,
) {
    val musicPlayer = LocalMusicPlayer.current
    val router = LocalRouter.current

    val playlists by musicPlayer.playlists.collectAsStateWithLifecycle()
    val state = playlists[PLAYLIST]?.state ?: MusicPlayer.State.Idle

    var selected by remember { mutableStateOf(value = setOf<AudioResource>(Ping)) }
    var loop by remember { mutableStateOf(value = true) }
    var shuffle by remember { mutableStateOf(value = false) }
    val entries: List<AudioResource> by lazy { listOf(Ping, Chime, Pulse, Drone) }

    Screen(
        onBackClick = { router.navigate(screen = Screen.Home, option = Router.NavOption.CLEAR) },
        topBar = { ActionBar(sessionStore = sessionStore) },
        bottomBar = { Navigation(sessionStore = sessionStore, selected = NavigationRoute.AUDIO) },
    ) {
        if (!musicPlayer.available) {
            Text(modifier = Modifier.align(alignment = Alignment.Center), text = getTranslation(key = "audio_unavailable"))
            return@Screen
        }

        LazyColumn(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(space = 8.dp)
        ) {
            item { Text(text = state.toString()) }

            item { Text(text = getTranslation(key = "audio_tracks")) }
            entries.forEach { track ->
                item {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(space = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Checkbox(
                            checked = track in selected,
                            onCheckedChange = { checked -> selected = if (checked) selected + track else selected - track }
                        )
                        Text(
                            text = track.path
                                .substringAfterLast(delimiter = '/')
                                .substringBeforeLast(delimiter = '.')
                                .replace(oldValue = "_", newValue = " ")
                                .replaceFirstChar { it.uppercase() },
                        )
                    }
                }
            }

            item {
                Text(text = getTranslation(key = "audio_loop"))
                Switch(checked = loop, onCheckedChange = { loop = it })
                Text(text = getTranslation(key = "audio_shuffle"))
                Switch(checked = shuffle, onCheckedChange = { shuffle = it })
            }

            item {
                Button(
                    modifier = Modifier.fillMaxWidth(),
                    style = ButtonStyle.FILLED,
                    text = "Set playlist",
                    enabled = selected.isNotEmpty(),
                ) {
                    musicPlayer.setPlaylist(
                        key = PLAYLIST,
                        playlist = entries.filter { it in selected }.map { it.path },
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(space = 8.dp)
                ) {
                    Button(
                        modifier = Modifier.weight(weight = 1f),
                        style = ButtonStyle.FILLED,
                        text = "Play",
                        enabled = state != MusicPlayer.State.Playing,
                    ) {
                        musicPlayer.play(key = PLAYLIST, loop = loop, shuffle = shuffle)
                    }
                    Button(
                        modifier = Modifier.weight(weight = 1f),
                        style = ButtonStyle.FILLED,
                        text = "Pause",
                        enabled = state == MusicPlayer.State.Playing,
                    ) {
                        musicPlayer.pause(key = PLAYLIST)
                    }
                    Button(
                        modifier = Modifier.weight(weight = 1f),
                        style = ButtonStyle.FILLED,
                        text = "Stop",
                        enabled = state != MusicPlayer.State.Idle,
                    ) {
                        musicPlayer.stop(key = PLAYLIST)
                    }
                }
            }
        }
    }
}

/** The key of the playlist the Audio Screen sets in the audio player. */
private const val PLAYLIST = "audio_screen"

@PreviewLightDark
@Composable
private fun AudioScreenPreview() = Preview {
    AudioScreen(
        sessionStore = previewStore(initialState = SessionState()),
    )
}
