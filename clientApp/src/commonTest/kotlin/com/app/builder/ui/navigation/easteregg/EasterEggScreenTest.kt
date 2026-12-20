package com.app.builder.ui.navigation.easteregg

import kotlin.test.Test
import kotlin.test.assertEquals
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.app.builder.data.storage.AppFile
import com.app.builder.data.storage.file.GamesFile
import com.app.builder.test.TestCase
import com.app.builder.ui.navigation.Screen

class EasterEggScreenTest: TestCase() {

    /** Verifies that the easter egg screen shows a cell for every game and that clicking one opens its game. */
    @Test
    fun gameCellsOpenTheirGame() = runUITest {
        router.navigate(screen = Screen.EasterEgg)

        val store = store { EasterEggScreenStore() }

        setUI { EasterEggScreen(store = store) }

        MiniGame.entries.forEach { game ->
            onNodeWithTag(testTag = game.translationKey).assertIsDisplayed().performClick()
            assertEquals(expected = listOf(Screen.EasterEgg, Screen.EasterEggGame(game = game)), actual = router.backStack.toList())
            router.back()
        }
    }

    /** Verifies that the roll credits cell opens the credits screen. */
    @Test
    fun rollCreditsOpensTheCredits() = runUITest {
        router.navigate(screen = Screen.EasterEgg)

        val store = store { EasterEggScreenStore() }

        setUI { EasterEggScreen(store = store) }

        onNodeWithTag(testTag = "easter_egg_credits").assertIsDisplayed().performClick()

        assertEquals(expected = listOf(Screen.EasterEgg, Screen.Credits), actual = router.backStack.toList())
    }

    /** Verifies that a game's cell shows its best score only once the game has one. */
    @Test
    fun gameCellsShowTheirBestScore() = runUITest {
        AppFile.games.save { GamesFile.Data(scores = mapOf(MiniGame.STACKER.name to 7)) }
        val store = store { EasterEggScreenStore() }

        setUI { EasterEggScreen(store = store) }

        waitUntil { store.state.best.isNotEmpty() }
        onNodeWithTag(testTag = "${MiniGame.STACKER.translationKey}_detail", useUnmergedTree = true).assertTextEquals("game_best: 7")
        onNodeWithTag(testTag = "${MiniGame.PUNCH_CLICKER.translationKey}_detail", useUnmergedTree = true).assertDoesNotExist()
    }

    /** Verifies that every game opens under its name, waiting to be started. */
    @Test
    fun gamesWaitToBeStarted() = runUITest {
        var gameStore by mutableStateOf(value = store { EasterEggGameScreenStore(state = EasterEggGameScreenState(game = MiniGame.entries.first())) })

        setUI { EasterEggGameScreen(store = gameStore) }

        MiniGame.entries.forEach { game ->
            gameStore = store { EasterEggGameScreenStore(state = EasterEggGameScreenState(game = game)) }
            waitForIdle()

            onNodeWithText(text = game.translationKey).assertIsDisplayed()
            onNodeWithTag(testTag = "game_start").assertIsDisplayed()
        }
    }

    /** Verifies that the mute button on the game's top bar mutes the sound of the game and turns it back on. */
    @Test
    fun muteButtonTogglesTheMute() = runUITest {
        val gameStore = store { EasterEggGameScreenStore(state = EasterEggGameScreenState(game = MiniGame.STACKER)) }

        setUI { EasterEggGameScreen(store = gameStore) }

        onNodeWithTag(testTag = "game_mute").assertIsDisplayed().performClick()
        waitUntil { gameStore.state.muted }

        onNodeWithTag(testTag = "game_mute").performClick()
        waitUntil { !gameStore.state.muted }
    }

    /** Verifies that the back button pops the easter egg screen off the back stack. */
    @Test
    fun backReturnsToThePreviousScreen() = runUITest {
        router.navigate(screen = Screen.UserProfile)
        router.navigate(screen = Screen.EasterEgg)

        val store = store { EasterEggScreenStore() }

        setUI { EasterEggScreen(store = store) }

        onNodeWithTag(testTag = "action_back").assertIsDisplayed().performClick()
        waitForIdle()

        assertEquals(expected = listOf(Screen.UserProfile), actual = router.backStack.toList())
    }
}
