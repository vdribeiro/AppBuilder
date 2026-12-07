package com.app.builder.ui.navigation.easteregg

import kotlinx.serialization.Serializable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Cable
import androidx.compose.material.icons.filled.Elevator
import androidx.compose.material.icons.filled.Extension
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.Nfc
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Style
import androidx.compose.material.icons.filled.TouchApp
import androidx.compose.material.icons.filled.ViewWeek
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
    WHACK_A_MOLE(translationKey = "easter_egg_whack_a_mole", icon = Icons.Default.Build),
    /** Repeats a growing sequence of cells. */
    SEQUENCE(translationKey = "easter_egg_sequence", icon = Icons.Default.Apps),
    /** Clicks as the hand of a clock crosses a mark. */
    ON_TIME_PUNCH(translationKey = "easter_egg_on_time_punch", icon = Icons.Default.Schedule),
    /** Finds the pairs among face-down cards. */
    MATCHING_PAIRS(translationKey = "easter_egg_matching_pairs", icon = Icons.Default.Style),
    /** Catches falling tags with a phone. */
    TAG_CATCHER(translationKey = "easter_egg_tag_catcher", icon = Icons.Default.Nfc),
    /** Slides numbered tiles into order. */
    SLIDING_TILES(translationKey = "easter_egg_sliding_tiles", icon = Icons.Default.Extension),
    /** Clicks as soon as an alarm goes off. */
    REACTION(translationKey = "easter_egg_reaction", icon = Icons.Default.Bolt),
    /** Finds the icon that differs from the rest. */
    ODD_ONE_OUT(translationKey = "easter_egg_odd_one_out", icon = Icons.Default.Search),
    /** Turns cable pieces until the cable joins two corners. */
    WIRE_CONNECT(translationKey = "easter_egg_wire_connect", icon = Icons.Default.Cable),
    /** Moves falling shifts to fill rows. */
    SHIFT_PLANNER(translationKey = "easter_egg_shift_planner", icon = Icons.Default.ViewWeek),
    /** Types back a reading shown for a moment. */
    METER_READING(translationKey = "easter_egg_meter_reading", icon = Icons.Default.Speed),
    /** Sends a lift to pick passengers up and deliver them in time. */
    ELEVATOR_DASH(translationKey = "easter_egg_elevator_dash", icon = Icons.Default.Elevator)
}
