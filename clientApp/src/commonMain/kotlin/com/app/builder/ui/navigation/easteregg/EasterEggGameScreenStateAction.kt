package com.app.builder.ui.navigation.easteregg

import kotlinx.serialization.Serializable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Cable
import androidx.compose.material.icons.filled.Extension
import androidx.compose.material.icons.filled.Inventory2
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.Nfc
import androidx.compose.material.icons.filled.Route
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Style
import androidx.compose.material.icons.filled.ToggleOn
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

    /** Mutes the sound of the game, or turns it back on if it is muted. */
    data object ToggleMute: EasterEggGameScreenAction
}

/**
 * State for the Easter egg game screen.
 *
 * @property game The game shown.
 * @property best The best score of the game on this device.
 * @property muted Whether the sound of the game is muted on this device.
 */
data class EasterEggGameScreenState(
    val game: MiniGame,
    val best: Int = 0,
    val muted: Boolean = false,
)

/**
 * The games of the Easter egg screen.
 *
 * @property translationKey The translation key of the game's name.
 * @property icon The game's icon.
 */
@Serializable
enum class MiniGame(val translationKey: String, val icon: ImageVector) {
    /** Catches falling tags with a phone. */
    TAG_CATCHER(translationKey = "easter_egg_tag_catcher", icon = Icons.Default.Nfc),
    /** Turns cable pieces until the cable joins two corners. */
    WIRE_CONNECT(translationKey = "easter_egg_wire_connect", icon = Icons.Default.Cable),
    /** Repeats a growing sequence of cells. */
    SEQUENCE(translationKey = "easter_egg_sequence", icon = Icons.Default.Apps),
    /** Drops sliding blocks on a tower. */
    STACKER(translationKey = "easter_egg_stacker", icon = Icons.Default.Layers),
    /** Counts the clicks of a round of ten seconds. */
    PUNCH_CLICKER(translationKey = "easter_egg_punch_clicker", icon = Icons.Default.TouchApp),
    /** Finds the pairs among face-down cards. */
    MATCHING_PAIRS(translationKey = "easter_egg_matching_pairs", icon = Icons.Default.Style),
    /** Finds the icon that differs from the rest. */
    ODD_ONE_OUT(translationKey = "easter_egg_odd_one_out", icon = Icons.Default.Search),
    /** Types back a reading shown for a moment. */
    METER_READING(translationKey = "easter_egg_meter_reading", icon = Icons.Default.Speed),
    /** Clicks as the hand of a clock crosses a mark. */
    ON_TIME_PUNCH(translationKey = "easter_egg_on_time_punch", icon = Icons.Default.Schedule),
    /** Turns every light of a box on with switches that change their neighbours. */
    FUSE_BOX(translationKey = "easter_egg_fuse_box", icon = Icons.Default.ToggleOn),
    /** Fixes the cells of a grid as they break. */
    WHACK_A_MOLE(translationKey = "easter_egg_whack_a_mole", icon = Icons.Default.Build),
    /** Counts the parts of one kind on a shelf shown for a moment. */
    STOCK_COUNT(translationKey = "easter_egg_stock_count", icon = Icons.Default.Inventory2),
    /** Visits the equipment of a floor by the shortest route. */
    ROUTE_PLANNER(translationKey = "easter_egg_route_planner", icon = Icons.Default.Route),
    /** Clicks as soon as an alarm goes off. */
    REACTION(translationKey = "easter_egg_reaction", icon = Icons.Default.Bolt),
    /** Slides numbered tiles into order. */
    SLIDING_TILES(translationKey = "easter_egg_sliding_tiles", icon = Icons.Default.Extension)
}
