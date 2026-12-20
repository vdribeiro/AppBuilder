package com.app.builder.ui.navigation.easteregg

import kotlinx.collections.immutable.toImmutableMap
import kotlinx.coroutines.Job
import com.app.builder.data.storage.AppFile
import com.app.builder.data.storage.StorageFile
import com.app.builder.data.storage.file.GamesFile
import com.app.builder.ui.store.Store

/**
 * Store backing the Easter egg screen, following the best score of each game on the device.
 *
 * @param state The initial [EasterEggScreenState].
 * @property gamesFile File holding the best score of each game.
 */
class EasterEggScreenStore(
    state: EasterEggScreenState = EasterEggScreenState(),
    private val gamesFile: StorageFile<GamesFile.Data> = AppFile.games,
): Store<EasterEggScreenState, Unit>(initialState = state) {
    init {
        setup()
    }

    /**
     * Observes the best score of each game.
     *
     * @return The [Job] representing this execution.
     */
    private fun setup(): Job = launch(id = "setup") {
        gamesFile.cache().observe(id = "best") { games ->
            val best = MiniGame.entries.mapNotNull { game -> games?.scores?.get(key = game.name)?.let { game to it } }.toMap().toImmutableMap()
            updateState { it.copy(best = best) }
        }
    }
}
