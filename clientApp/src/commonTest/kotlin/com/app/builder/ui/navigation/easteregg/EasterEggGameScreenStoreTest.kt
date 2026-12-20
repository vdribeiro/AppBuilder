package com.app.builder.ui.navigation.easteregg

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import com.app.builder.data.storage.AppFile
import com.app.builder.test.TestCase

class EasterEggGameScreenStoreTest: TestCase() {

    /**
     * Keeps the store's state observed, as a rendered game screen would.
     *
     * @param store The store to observe.
     * @return The collecting [Job].
     */
    private fun TestScope.subscribe(store: EasterEggGameScreenStore): Job = backgroundScope.launch { store.stateFlow.collect {} }

    /** Verifies that a score is saved as the best score of its game only when it beats the one saved, and that the state follows it. */
    @Test
    fun saveScoreKeepsTheBest() = runUnitTest {
        val store = store { EasterEggGameScreenStore(state = EasterEggGameScreenState(game = MiniGame.STACKER)) }
        subscribe(store = store)

        store.send(action = EasterEggGameScreenAction.SaveScore(score = 7))
        testScheduler.advanceUntilIdle()
        assertEquals(expected = mapOf(MiniGame.STACKER.name to 7), actual = AppFile.games.load()?.scores)
        assertEquals(expected = 7, actual = store.state.best)

        store.send(action = EasterEggGameScreenAction.SaveScore(score = 3))
        testScheduler.advanceUntilIdle()
        assertEquals(expected = mapOf(MiniGame.STACKER.name to 7), actual = AppFile.games.load()?.scores)
        assertEquals(expected = 7, actual = store.state.best)
    }

    /** Verifies that each game keeps its own best score. */
    @Test
    fun scoresAreKeptPerGame() = runUnitTest {
        val stacker = store { EasterEggGameScreenStore(state = EasterEggGameScreenState(game = MiniGame.STACKER)) }
        val clicker = store { EasterEggGameScreenStore(state = EasterEggGameScreenState(game = MiniGame.PUNCH_CLICKER)) }
        subscribe(store = stacker)
        subscribe(store = clicker)

        stacker.send(action = EasterEggGameScreenAction.SaveScore(score = 4))
        clicker.send(action = EasterEggGameScreenAction.SaveScore(score = 60))
        testScheduler.advanceUntilIdle()

        assertEquals(expected = 4, actual = stacker.state.best)
        assertEquals(expected = 60, actual = clicker.state.best)
    }

    /** Verifies that toggling the mute saves it for the game alone, and that toggling it again removes it. */
    @Test
    fun toggleMuteIsKeptPerGame() = runUnitTest {
        val stacker = store { EasterEggGameScreenStore(state = EasterEggGameScreenState(game = MiniGame.STACKER)) }
        val clicker = store { EasterEggGameScreenStore(state = EasterEggGameScreenState(game = MiniGame.PUNCH_CLICKER)) }
        subscribe(store = stacker)
        subscribe(store = clicker)

        stacker.send(action = EasterEggGameScreenAction.ToggleMute)
        testScheduler.advanceUntilIdle()
        assertEquals(expected = setOf(MiniGame.STACKER.name), actual = AppFile.games.load()?.mutes)
        assertEquals(expected = true, actual = stacker.state.muted)
        assertEquals(expected = false, actual = clicker.state.muted)

        stacker.send(action = EasterEggGameScreenAction.ToggleMute)
        testScheduler.advanceUntilIdle()
        assertEquals(expected = emptySet(), actual = AppFile.games.load()?.mutes)
        assertEquals(expected = false, actual = stacker.state.muted)
    }
}
