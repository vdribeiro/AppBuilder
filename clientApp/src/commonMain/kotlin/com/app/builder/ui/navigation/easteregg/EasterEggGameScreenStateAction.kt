package com.app.builder.ui.navigation.easteregg

import kotlinx.serialization.Serializable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.TouchApp
import androidx.compose.ui.graphics.vector.ImageVector

/** The set of user-triggered intents available within an Easter egg game. */
sealed interface EasterEggGameScreenAction {
    /**
     * Saves the score of a finished round if it beats the best score.
     *
     * @param score The score of the round.
     */
    data class SaveScore(val score: Int): EasterEggGameScreenAction
}

/**
 * State for the Easter egg game screen.
 *
 * @property game The game shown.
 * @property best The best score of the game on this device.
 */
data class EasterEggGameScreenState(
    val game: MiniGame,
    val best: Int = 0,
)

/**
 * The games of the Easter egg screen.
 *
 * @property translationKey The translation key of the game's name.
 * @property icon The game's icon.
 */
@Serializable
enum class MiniGame(val translationKey: String, val icon: ImageVector) {
    /** Drops sliding blocks on a tower. */
    STACKER(translationKey = "easter_egg_stacker", icon = Icons.Default.Layers),
    /** Counts the clicks of a round of ten seconds. */
    PUNCH_CLICKER(translationKey = "easter_egg_punch_clicker", icon = Icons.Default.TouchApp),
    /** Fixes the cells of a grid as they break. */
    WHACK_A_MOLE(translationKey = "easter_egg_whack_a_mole", icon = Icons.Default.Build)
}
