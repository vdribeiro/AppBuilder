package com.app.builder.ui.navigation.easteregg

import kotlinx.coroutines.Job
import com.app.builder.core.telemetry.Telemetry
import com.app.builder.data.storage.AppFile
import com.app.builder.data.storage.StorageFile
import com.app.builder.ui.store.Store

/**
 * Store backing the Easter egg game screen, keeping the best score of its game and whether its sound is muted on the device.
 *
 * @param state The initial [EasterEggGameScreenState].
 * @property storageFile File holding the best score of each game, by the game's name.
 * @property mutesFile File holding the names of the games whose sound is muted.
 */
class EasterEggGameScreenStore(
    state: EasterEggGameScreenState,
    private val storageFile: StorageFile<Map<String, Int>> = AppFile.GameScores,
    private val mutesFile: StorageFile<Set<String>> = AppFile.GameMutes,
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
        storageFile.cache().observe(id = "best") { scores ->
            updateState { it.copy(best = scores?.get(key = state.game.name) ?: 0) }
        }
        mutesFile.cache().observe(id = "muted") { mutes ->
            updateState { it.copy(muted = state.game.name in mutes.orEmpty()) }
        }
    }

    /**
     * Mutes the sound of the game, or turns it back on if it is muted.
     *
     * @param state State holding the game.
     * @return The [Job] representing this execution.
     */
    private fun toggleMute(state: EasterEggGameScreenState): Job = launch(id = "toggleMute") {
        val saved = mutesFile.save { mutes ->
            if (state.game.name in mutes.orEmpty()) mutes.orEmpty() - state.game.name else mutes.orEmpty() + state.game.name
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
        val saved = storageFile.save { scores ->
            val best = scores?.get(key = state.game.name) ?: 0
            if (action.score > best) scores.orEmpty() + (state.game.name to action.score) else scores
        }
        if (!saved) Telemetry.error(tag = TAG, message = "Unable to save the score of ${state.game}")
    }

    companion object {
        private const val TAG = "EasterEggGameStore"
    }
}
