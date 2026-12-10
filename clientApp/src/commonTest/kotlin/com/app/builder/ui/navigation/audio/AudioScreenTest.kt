package com.app.builder.ui.navigation.audio

import kotlin.test.Test
import kotlin.test.assertEquals
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasAnySibling
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isSelected
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import com.app.builder.Dependency.getUserDependency
import com.app.builder.core.config.ClientFlags
import com.app.builder.core.media.MusicPlayer
import com.app.builder.core.media.SoundEffects
import com.app.builder.test.FakeData
import com.app.builder.test.TestCase
import com.app.builder.ui.LocalMusicPlayer
import com.app.builder.ui.LocalSoundEffects
import com.app.builder.ui.component.session.SessionState
import com.app.builder.ui.component.session.SessionStore

/** Reports itself as available so the screen renders its controls and records the tracks it is asked to skip to, without reaching any platform media API. */
private class FakeMusicPlayer: MusicPlayer() {
    /** The track indexes skipped to so far. */
    val skipped = mutableListOf<Int>()

    override val available: Boolean = true

    override fun platformSkip(key: String, index: Int, playing: Boolean) {
        skipped.add(element = index)
    }
}

/** Reports itself as available and records the sounds it is asked to play, without reaching any platform media API. */
private class FakeSoundEffects: SoundEffects() {
    /** The resources played so far. */
    val played = mutableListOf<String>()

    override val available: Boolean = true

    override fun platformPlay(sound: String) {
        played.add(element = sound)
    }
}

class AudioScreenTest: TestCase() {

    override suspend fun beforeTest() {
        super.beforeTest()
        ClientFlags.set { it.copy(http = true, audio = true) }
    }

    /**
     * Scrolls the audio list to the first node with the given text.
     *
     * @param text The text of the node.
     */
    private fun ComposeUiTest.scrollTo(text: String) {
        onNode(matcher = hasScrollToNodeAction() and hasAnyAncestor(matcher = hasTestTag(testTag = "audio_list"))).performScrollToNode(matcher = hasText(text = text))
    }

    /** Verifies that the audio screen renders its bars, track list and loaded playlist, that its current track and transport controls follow the player's state, that the next and previous buttons skip tracks, and that a sound button plays its sound. */
    @Test
    fun audioScreen() = runUITest {
        val authenticatedUseCases = dependency.get()
            .getUserDependency(account = FakeData.adminAccount)
            .useCases
        authenticatedUseCases.authenticationUseCases.login(credentials = FakeData.adminCredentials)

        val sessionStore = store { SessionStore(state = SessionState(), authenticationUseCases = authenticatedUseCases.authenticationUseCases) }
        val musicPlayer = FakeMusicPlayer()
        val soundEffects = FakeSoundEffects()

        setUI {
            CompositionLocalProvider(LocalMusicPlayer provides musicPlayer, LocalSoundEffects provides soundEffects) {
                AudioScreen(sessionStore = sessionStore)
            }
        }

        onNodeWithTag(testTag = "action_bar").assertIsDisplayed()
        onNodeWithTag(testTag = "navigation_bar").assertIsDisplayed()
        onNodeWithText(text = "Rush").assertIsDisplayed()
        onNodeWithText(text = "audio_playlist_empty").assertIsDisplayed()

        // Idle: nothing is playing yet, so only Play is offered.
        scrollTo(text = "audio_play")
        onNodeWithText(text = "audio_play").assertIsEnabled()
        onNodeWithText(text = "audio_pause").assertIsNotEnabled()
        onNodeWithText(text = "audio_stop").assertIsNotEnabled()

        // No track is selected by default, so there is no playlist to set.
        onNodeWithText(text = "audio_set_playlist").assertIsNotEnabled()

        scrollTo(text = "Rush")
        onNode(matcher = isToggleable() and hasAnySibling(matcher = hasText(text = "Rush"))).performClick()
        scrollTo(text = "audio_play")

        // Setting a playlist leaves the player idle, so the controls do not move.
        onNodeWithText(text = "audio_set_playlist").assertIsEnabled().performClick()
        waitForIdle()

        scrollTo(text = "audio_playlist")
        onAllNodesWithText(text = "Rush").assertCountEquals(expectedSize = 2)
        onNodeWithText(text = "audio_playlist_empty").assertDoesNotExist()
        onNode(matcher = hasText(text = "Rush") and isSelected()).assertDoesNotExist()
        scrollTo(text = "audio_play")
        onNodeWithText(text = "audio_play").assertIsEnabled()
        onNodeWithText(text = "audio_pause").assertIsNotEnabled()
        onNodeWithText(text = "audio_stop").assertIsNotEnabled()

        // Playing: Play gives way to Pause and Stop.
        onNodeWithText(text = "audio_play").performClick()
        waitUntil { musicPlayer.playlists.value.values.single().state == MusicPlayer.State.Playing }

        scrollTo(text = "audio_playlist")
        onNode(matcher = hasText(text = "Rush") and isSelected()).assertIsDisplayed()
        scrollTo(text = "audio_play")
        onNodeWithText(text = "audio_play").assertIsNotEnabled()
        onNodeWithText(text = "audio_pause").assertIsEnabled()
        onNodeWithText(text = "audio_stop").assertIsEnabled()
        onNodeWithText(text = "audio_previous").assertIsEnabled()
        onNodeWithText(text = "audio_next").assertIsEnabled()

        // Skipping: the single track of the playlist is both its next and its previous track.
        onNodeWithText(text = "audio_next").performClick()
        onNodeWithText(text = "audio_previous").performClick()
        waitUntil { musicPlayer.skipped == listOf(0, 0) }

        // Paused: playback can resume or be stopped.
        onNodeWithText(text = "audio_pause").performClick()
        waitUntil { musicPlayer.playlists.value.values.single().state == MusicPlayer.State.Paused }

        scrollTo(text = "audio_playlist")
        onNode(matcher = hasText(text = "Rush") and isSelected()).assertIsDisplayed()
        scrollTo(text = "audio_play")
        onNodeWithText(text = "audio_play").assertIsEnabled()
        onNodeWithText(text = "audio_pause").assertIsNotEnabled()
        onNodeWithText(text = "audio_stop").assertIsEnabled()

        // Stopped: back to the idle controls.
        onNodeWithText(text = "audio_stop").performClick()
        waitUntil { musicPlayer.playlists.value.values.single().state == MusicPlayer.State.Idle }

        scrollTo(text = "audio_playlist")
        onNode(matcher = hasText(text = "Rush") and isSelected()).assertDoesNotExist()
        scrollTo(text = "audio_play")
        onNodeWithText(text = "audio_play").assertIsEnabled()
        onNodeWithText(text = "audio_pause").assertIsNotEnabled()
        onNodeWithText(text = "audio_stop").assertIsNotEnabled()
        onNodeWithText(text = "audio_previous").assertIsNotEnabled()
        onNodeWithText(text = "audio_next").assertIsNotEnabled()

        // Sound effects: each sound has a button that plays it.
        scrollTo(text = "Click")
        onNodeWithText(text = "Click").performClick()
        waitForIdle()

        assertEquals(expected = listOf("tracks/click.wav"), actual = soundEffects.played)
    }
}
