package com.app.builder.ui.component.game

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.MeetingRoom
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.tooling.preview.PreviewLightDark
import androidx.compose.ui.unit.dp
import com.app.builder.data.resource.AudioResource
import com.app.builder.ui.LocalMusicPlayer
import com.app.builder.ui.LocalSoundEffects
import com.app.builder.ui.LocalTypography
import com.app.builder.ui.Preview
import com.app.builder.ui.core.card.Card
import com.app.builder.ui.core.image.Icon
import com.app.builder.ui.core.text.Text
import com.app.builder.ui.media.LoopingTrack
import com.app.builder.ui.media.rememberSound

/** The number of cells on each side of the floor. */
private const val GRID_SIDE = 5

/** The cell of the entrance, where every route starts: the bottom left corner. */
private const val ENTRANCE = GRID_SIDE * (GRID_SIDE - 1)

/** The number of floors of a round. */
private const val FLOORS = 5

/** The score of a floor walked by the shortest route. */
private const val FLOOR_SCORE = 10

/** The number of equipment on the first floor, each floor after it having one more up to [MOST_STOPS]. */
private const val FIRST_STOPS = 4

/** The most equipment a floor has. */
private const val MOST_STOPS = 6

/**
 * Counts the steps between two cells, walking along rows and columns.
 *
 * @param one A cell.
 * @param other Another cell.
 * @return The number of steps.
 */
private fun steps(one: Int, other: Int): Int = abs(n = one % GRID_SIDE - other % GRID_SIDE) + abs(n = one / GRID_SIDE - other / GRID_SIDE)

/**
 * Counts the steps of a route that starts at the entrance.
 *
 * @return The number of steps.
 */
private fun List<Int>.routeSteps(): Int = (listOf(ENTRANCE) + this).zipWithNext { one, other -> steps(one = one, other = other) }.sum()

/**
 * Finds the fewest steps that visit every stop.
 *
 * @param from The cell the walk starts at.
 * @param stops The cells to visit.
 * @return The number of steps of the shortest route.
 */
private fun fewestSteps(from: Int, stops: List<Int>): Int =
    if (stops.isEmpty()) 0 else stops.minOf { steps(one = from, other = it) + fewestSteps(from = it, stops = stops - it) }

/**
 * Places the equipment of a floor on random cells other than the entrance.
 *
 * @param floor The index of the floor in the round.
 * @return The cells of the equipment.
 */
private fun randomStops(floor: Int): List<Int> =
    (0 until GRID_SIDE * GRID_SIDE).filter { it != ENTRANCE }.shuffled().take(n = min(a = MOST_STOPS, b = FIRST_STOPS + floor))

/**
 * A game where equipment is spread over a floor and clicking it sets the order it is visited in, walking from the entrance. A floor scores ten points less one for each step its route takes over the shortest one, with a sound when it is the shortest, and a round is five floors.
 *
 * @param modifier The [Modifier] to be applied to the root layout.
 * @param best The best score so far.
 * @param onScore Callback invoked with the score of a round when it ends.
 */
@Composable
fun RoutePlannerGame(
    modifier: Modifier = Modifier,
    best: Int = 0,
    onScore: (Int) -> Unit = {},
) {
    val musicPlayer = LocalMusicPlayer.current
    val typography = LocalTypography.current
    val soundEffects = LocalSoundEffects.current
    val playStop = rememberSound(soundEffects = soundEffects, sound = AudioResource.Click.path)
    val playShortest = rememberSound(soundEffects = soundEffects, sound = AudioResource.Catch.path)
    var stops by remember { mutableStateOf(value = emptyList<Int>()) }
    var route by remember { mutableStateOf(value = emptyList<Int>()) }
    var floor by remember { mutableIntStateOf(value = 0) }
    var score by remember { mutableIntStateOf(value = 0) }
    var playing by remember { mutableStateOf(value = false) }
    var over by remember { mutableStateOf(value = false) }

    LoopingTrack(musicPlayer = musicPlayer, key = "route_planner_music", track = AudioResource.Stroll.path, playing = playing)

    Column(
        modifier = modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(space = 16.dp),
    ) {
        GameStatus(score = score, best = max(a = best, b = if (over) score else 0))
        Box(
            modifier = Modifier
                .weight(weight = 1f)
                .fillMaxWidth(),
            contentAlignment = Alignment.Center,
        ) {
            Column(
                modifier = Modifier.widthIn(max = 360.dp),
                verticalArrangement = Arrangement.spacedBy(space = 8.dp),
            ) {
                repeat(times = GRID_SIDE) { row ->
                    Row(horizontalArrangement = Arrangement.spacedBy(space = 8.dp)) {
                        repeat(times = GRID_SIDE) { column ->
                            val cell = row * GRID_SIDE + column
                            val visit = route.indexOf(element = cell)
                            Card(
                                modifier = Modifier
                                    .testTag(tag = "route_planner_cell_$cell")
                                    .weight(weight = 1f)
                                    .aspectRatio(ratio = 1f)
                                    .clickable(enabled = playing && cell in stops && visit < 0) {
                                        playStop()
                                        val walked = route + cell
                                        if (walked.size < stops.size) {
                                            route = walked
                                            return@clickable
                                        }
                                        val extra = walked.routeSteps() - fewestSteps(from = ENTRANCE, stops = stops)
                                        val total = score + max(a = 0, b = FLOOR_SCORE - extra)
                                        if (extra == 0) playShortest()
                                        score = total
                                        if (floor + 1 < FLOORS) {
                                            floor++
                                            stops = randomStops(floor = floor)
                                            route = emptyList()
                                        } else {
                                            route = walked
                                            playing = false
                                            over = true
                                            onScore(total)
                                        }
                                    },
                                selected = cell == ENTRANCE || visit >= 0,
                            ) {
                                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                    when {
                                        cell == ENTRANCE -> Icon(imageVector = Icons.Default.MeetingRoom)
                                        visit >= 0 -> Text(text = (visit + 1).toString(), style = typography.titleLarge)
                                        cell in stops -> Icon(imageVector = Icons.Default.Build)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
        GameStart(
            hint = "game_route_planner_hint",
            over = over,
            playing = playing,
            onStart = {
                score = 0
                floor = 0
                stops = randomStops(floor = 0)
                route = emptyList()
                over = false
                playing = true
            },
            onStop = {
                playing = false
                stops = emptyList()
                route = emptyList()
                floor = 0
                score = 0
                over = false
            },
        )
    }
}

@PreviewLightDark
@Composable
private fun RoutePlannerGamePreview() = Preview {
    RoutePlannerGame()
}
