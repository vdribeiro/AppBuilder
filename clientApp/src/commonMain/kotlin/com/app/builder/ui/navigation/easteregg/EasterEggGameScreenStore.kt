package com.app.builder.ui.navigation.easteregg

import kotlinx.coroutines.Job
import com.app.builder.core.telemetry.Telemetry
import com.app.builder.data.storage.AppFile
import com.app.builder.data.storage.StorageFile
import com.app.builder.data.storage.file.GamesFile
import com.app.builder.ui.store.Store

/**
 * Store backing the Easter egg game screen, keeping the best score of its game and whether its sound is muted on the device.
 *
 * @param state The initial [EasterEggGameScreenState].
 * @property gamesFile File holding the best score of each game and the games whose sound is muted.
 */
class EasterEggGameScreenStore(
    state: EasterEggGameScreenState,
    private val gamesFile: StorageFile<GamesFile.Data> = AppFile.games,
): Store<EasterEggGameScreenState, EasterEggGameScreenAction>(initialState = state) {
    init {
        setup(state = state)
    }

    override fun reducer(state: EasterEggGameScreenState, action: EasterEggGameScreenAction) {
        super.reducer(state = state, action = action)
        when (action) {
            is EasterEggGameScreenAction.SaveScore -> saveScore(state = state, action = action)
            EasterEggGameScreenAction.ToggleMute -> toggleMute(state = state)
        }
    }

    /**
     * Observes the best score of the game and whether its sound is muted.
     *
     * @param state State holding the game.
     * @return The [Job] representing this execution.
     */
    private fun setup(state: EasterEggGameScreenState): Job = launch(id = "setup") {
        gamesFile.cache().observe(id = "games") { games ->
            updateState { it.copy(best = games?.scores?.get(key = state.game.name) ?: 0, muted = state.game.name in games?.mutes.orEmpty()) }
        }
    }

    /**
     * Mutes the sound of the game, or turns it back on if it is muted.
     *
     * @param state State holding the game.
     * @return The [Job] representing this execution.
     */
    private fun toggleMute(state: EasterEggGameScreenState): Job = launch(id = "toggleMute") {
        val saved = gamesFile.save { games ->
            val data = games ?: GamesFile.Data()
            data.copy(mutes = if (state.game.name in data.mutes) data.mutes - state.game.name else data.mutes + state.game.name)
        }
        if (!saved) Telemetry.error(tag = TAG, message = "Unable to save the mute of ${state.game}")
    }

    /**
     * Saves the score as the best score of the game if it beats the one saved.
     *
     * @param state State holding the game.
     * @param action Action holding the score of the round.
     * @return The [Job] representing this execution.
     */
    private fun saveScore(state: EasterEggGameScreenState, action: EasterEggGameScreenAction.SaveScore): Job = launch(id = "saveScore") {
        val saved = gamesFile.save { games ->
            val data = games ?: GamesFile.Data()
            val best = data.scores[state.game.name] ?: 0
            if (action.score > best) data.copy(scores = data.scores + (state.game.name to action.score)) else games
        }
        if (!saved) Telemetry.error(tag = TAG, message = "Unable to save the score of ${state.game}")
    }

    companion object {
        private const val TAG = "EasterEggGameStore"
    }
}
