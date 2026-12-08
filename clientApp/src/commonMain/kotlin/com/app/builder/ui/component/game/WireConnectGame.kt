package com.app.builder.ui.component.game

import kotlin.math.max
import kotlin.random.Random
import kotlinx.coroutines.delay
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.tooling.preview.PreviewLightDark
import androidx.compose.ui.unit.dp
import com.app.builder.data.resource.AudioResource
import com.app.builder.ui.LocalColorScheme
import com.app.builder.ui.LocalMusicPlayer
import com.app.builder.ui.LocalSoundEffects
import com.app.builder.ui.Preview
import com.app.builder.ui.core.card.Card
import com.app.builder.ui.media.LoopingTrack
import com.app.builder.ui.media.rememberSound

/** The number of cells on each side of the board. */
private const val BOARD_SIDE = 4

/** The length of a round, in seconds. */
private const val ROUND_SECONDS = 60

/** The top side of a cell, as a bit of the cell's open sides. */
private const val NORTH = 1

/** The right side of a cell, as a bit of the cell's open sides. */
private const val EAST = 2

/** The bottom side of a cell, as a bit of the cell's open sides. */
private const val SOUTH = 4

/** The left side of a cell, as a bit of the cell's open sides. */
private const val WEST = 8

/** The sides of a cell, clockwise from the top. */
private val sides = listOf(NORTH, EAST, SOUTH, WEST)

/** The cell the cable starts at. */
private const val SOURCE = 0

/** The cell the cable has to reach. */
private const val SINK = BOARD_SIDE * BOARD_SIDE - 1

/**
 * Turns the open sides of a cell a quarter clockwise.
 *
 * @return The open sides after the turn.
 */
private fun Int.turned(): Int = ((this shl 1) or (this shr 3)) and 0xF

/**
 * Gets the side facing the given side from the cell next to it.
 *
 * @param side A side of a cell.
 * @return The opposite side.
 */
private fun opposite(side: Int): Int = when (side) {
    NORTH -> SOUTH
    EAST -> WEST
    SOUTH -> NORTH
    else -> EAST
}

/**
 * Gets the cell next to a cell on one of its sides.
 *
 * @param cell The cell's index.
 * @param side The side of the cell.
 * @return The index of the cell on that side, or `null` at the edge of the board.
 */
private fun neighbour(cell: Int, side: Int): Int? = when (side) {
    NORTH -> (cell - BOARD_SIDE).takeIf { it >= 0 }
    EAST -> (cell + 1).takeIf { it % BOARD_SIDE != 0 }
    SOUTH -> (cell + BOARD_SIDE).takeIf { it < BOARD_SIDE * BOARD_SIDE }
    else -> (cell - 1).takeIf { cell % BOARD_SIDE != 0 }
}

/**
 * Extends a path of cells, each next to the one before, until it reaches the [SINK] without crossing itself.
 *
 * @param path The cells walked so far.
 * @return The whole path, or `null` if this path can't reach the [SINK].
 */
private fun extend(path: List<Int>): List<Int>? {
    val cell = path.last()
    if (cell == SINK) return path
    return sides.shuffled().firstNotNullOfOrNull { side ->
        neighbour(cell = cell, side = side)?.takeIf { it !in path }?.let { extend(path = path + it) }
    }
}

/**
 * Finds the cells the cable reaches from the [SOURCE], following sides open on both cells they join.
 *
 * @return The indexes of the cells reached, the [SOURCE] included.
 */
private fun List<Int>.powered(): Set<Int> {
    val reached = mutableSetOf(SOURCE)
    val pending = mutableListOf(SOURCE)
    while (pending.isNotEmpty()) {
        val cell = pending.removeAt(index = pending.lastIndex)
        sides.filter { this[cell] and it != 0 }.forEach { side ->
            val next = neighbour(cell = cell, side = side) ?: return@forEach
            if (this[next] and opposite(side = side) != 0 && reached.add(element = next)) pending.add(element = next)
        }
    }
    return reached
}

/**
 * Builds a board holding a cable from the [SOURCE] to the [SINK] among spare pieces, every piece turned at random.
 *
 * @return The open sides of each cell, with the cable not yet joined.
 */
private fun randomWires(): List<Int> {
    val path = extend(path = listOf(SOURCE)).orEmpty()
    val wires = MutableList(size = BOARD_SIDE * BOARD_SIDE) { if (Random.nextBoolean()) NORTH or SOUTH else NORTH or EAST }
    path.forEachIndexed { index, cell ->
        wires[cell] = listOfNotNull(path.getOrNull(index = index - 1), path.getOrNull(index = index + 1))
            .sumOf { other -> sides.first { neighbour(cell = cell, side = it) == other } }
    }
    while (true) {
        val turned = wires.map { piece -> (0 until Random.nextInt(until = 4)).fold(initial = piece) { open, _ -> open.turned() } }
        if (SINK !in turned.powered()) return turned
    }
}

/**
 * A game where a board of cable pieces hides a cable from one corner to the opposite one, and clicking a piece turns it a quarter. Joining both corners sounds, scores a point and deals a new board, for a round of sixty seconds that starts after a countdown.
 *
 * @param modifier The [Modifier] to be applied to the root layout.
 * @param best The best score so far.
 * @param onScore Callback invoked with the score of a round when it ends.
 */
@Composable
fun WireConnectGame(
    modifier: Modifier = Modifier,
    best: Int = 0,
    onScore: (Int) -> Unit = {},
) {
    val musicPlayer = LocalMusicPlayer.current
    val colorScheme = LocalColorScheme.current
    val currentOnScore by rememberUpdatedState(newValue = onScore)
    val soundEffects = LocalSoundEffects.current
    val playJoined = rememberSound(soundEffects = soundEffects, sound = AudioResource.Catch.path)
    var wires by remember { mutableStateOf<List<Int>?>(value = null) }
    var score by remember { mutableIntStateOf(value = 0) }
    var remaining by remember { mutableIntStateOf(value = ROUND_SECONDS) }
    var countdown by remember { mutableStateOf<Int?>(value = null) }
    var playing by remember { mutableStateOf(value = false) }
    var over by remember { mutableStateOf(value = false) }
    val powered = wires?.powered().orEmpty()

    LaunchedEffect(key1 = playing) {
        if (!playing) return@LaunchedEffect
        remaining = ROUND_SECONDS
        while (remaining > 0) {
            delay(timeMillis = 1000L)
            remaining--
        }
        currentOnScore(score)
        wires = null
        over = true
        playing = false
    }

    LoopingTrack(musicPlayer = musicPlayer, key = "wire_connect_music", track = AudioResource.Circuit.path, playing = playing)

    Column(
        modifier = modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(space = 16.dp),
    ) {
        GameStatus(score = score, best = max(a = best, b = if (over) score else 0), time = remaining.toString())
        Box(
            modifier = Modifier
                .weight(weight = 1f)
                .fillMaxWidth(),
            contentAlignment = Alignment.Center,
        ) {
            GameCountdown(
                count = countdown,
                onCount = {
                    countdown = it
                    if (it == null) {
                        wires = randomWires()
                        playing = true
                    }
                },
            )
            if (countdown == null) Column(
                modifier = Modifier.widthIn(max = 360.dp),
                verticalArrangement = Arrangement.spacedBy(space = 8.dp),
            ) {
                repeat(times = BOARD_SIDE) { row ->
                    Row(horizontalArrangement = Arrangement.spacedBy(space = 8.dp)) {
                        repeat(times = BOARD_SIDE) { column ->
                            val cell = row * BOARD_SIDE + column
                            val open = wires?.get(index = cell) ?: 0
                            Card(
                                modifier = Modifier
                                    .testTag(tag = "wire_connect_cell_$cell")
                                    .weight(weight = 1f)
                                    .aspectRatio(ratio = 1f)
                                    .clickable(enabled = playing) {
                                        val turned = wires?.mapIndexed { index, piece -> if (index == cell) piece.turned() else piece } ?: return@clickable
                                        if (SINK in turned.powered()) {
                                            playJoined()
                                            score++
                                            wires = randomWires()
                                        } else {
                                            wires = turned
                                        }
                                    },
                                selected = cell == SOURCE || cell == SINK,
                            ) {
                                Canvas(modifier = Modifier.fillMaxSize()) {
                                    val color = if (cell in powered) colorScheme.primary else colorScheme.secondary
                                    if (open != 0) drawCircle(color = color, radius = 5.dp.toPx())
                                    sides.filter { open and it != 0 }.forEach { side ->
                                        val end = when (side) {
                                            NORTH -> Offset(x = center.x, y = 0f)
                                            EAST -> Offset(x = size.width, y = center.y)
                                            SOUTH -> Offset(x = center.x, y = size.height)
                                            else -> Offset(x = 0f, y = center.y)
                                        }
                                        drawLine(color = color, start = center, end = end, strokeWidth = 6.dp.toPx(), cap = StrokeCap.Round)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
        GameStart(
            hint = "game_wire_connect_hint",
            over = over,
            playing = playing || countdown != null,
            onStart = {
                score = 0
                remaining = ROUND_SECONDS
                over = false
                countdown = COUNTDOWN_START
            },
            onStop = {
                playing = false
                countdown = null
                wires = null
                score = 0
                remaining = ROUND_SECONDS
                over = false
            },
        )
    }
}

@PreviewLightDark
@Composable
private fun WireConnectGamePreview() = Preview {
    WireConnectGame()
}
