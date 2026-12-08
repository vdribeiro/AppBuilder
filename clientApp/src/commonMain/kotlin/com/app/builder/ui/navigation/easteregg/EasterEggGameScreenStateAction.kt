package com.app.builder.ui.navigation.easteregg

import kotlinx.serialization.Serializable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Cable
import androidx.compose.material.icons.filled.Extension
import androidx.compose.material.icons.filled.Inbox
import androidx.compose.material.icons.filled.Inventory2
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.Nfc
import androidx.compose.material.icons.filled.Route
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Stairs
import androidx.compose.material.icons.filled.Style
import androidx.compose.material.icons.filled.ToggleOn
import androidx.compose.material.icons.filled.TouchApp
import androidx.compose.material.icons.filled.WaterDrop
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
    /** Types back a reading shown for a moment. */
    METER_READING(translationKey = "easter_egg_meter_reading", icon = Icons.Default.Speed),
    /** Keeps the needle of a gauge inside a moving zone. */
    PIPE_PRESSURE(translationKey = "easter_egg_pipe_pressure", icon = Icons.Default.WaterDrop),
    /** Sends work orders to their team in time. */
    WORK_ORDER_SORT(translationKey = "easter_egg_work_order_sort", icon = Icons.Default.Inbox),
    /** Visits the equipment of a floor by the shortest route. */
    ROUTE_PLANNER(translationKey = "easter_egg_route_planner", icon = Icons.Default.Route),
    /** Turns every light of a box on with switches that change their neighbours. */
    FUSE_BOX(translationKey = "easter_egg_fuse_box", icon = Icons.Default.ToggleOn),
    /** Counts the parts of one kind on a shelf shown for a moment. */
    STOCK_COUNT(translationKey = "easter_egg_stock_count", icon = Icons.Default.Inventory2),
    /** Climbs a ladder by clicking the side of each rung. */
    LADDER_CLIMB(translationKey = "easter_egg_ladder_climb", icon = Icons.Default.Stairs)
}
