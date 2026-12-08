package com.app.builder.ui.component.game

import kotlin.math.abs
import kotlin.math.max
import kotlin.random.Random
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
import com.app.builder.ui.LocalTypography
import com.app.builder.ui.Preview
import com.app.builder.ui.core.card.Card
import com.app.builder.ui.core.text.Text
import com.app.builder.ui.media.LoopingTrack

/** The number of cells on each side of the board. */
private const val BOARD_SIDE = 3

/** The score of a round solved without moves, each move taking a point off. */
private const val FULL_SCORE = 300

/** The tiles in order, the empty cell last as `0`. */
private val solved = (1 until BOARD_SIDE * BOARD_SIDE) + 0

/**
 * Checks whether two cells of the board share a side.
 *
 * @param one A cell's index.
 * @param other Another cell's index.
 * @return `true` if the cells are next to each other on a row or a column.
 */
private fun adjacent(one: Int, other: Int): Boolean =
    abs(n = one / BOARD_SIDE - other / BOARD_SIDE) + abs(n = one % BOARD_SIDE - other % BOARD_SIDE) == 1

/**
 * Moves the tile of a cell into the empty cell.
 *
 * @param cell The index of the cell holding the tile.
 * @return The tiles after the move.
 */
private fun List<Int>.slide(cell: Int): List<Int> = toMutableList().also {
    it[indexOf(element = 0)] = this[cell]
    it[cell] = 0
}

/**
 * Shuffles the tiles by sliding random tiles from the solved board.
 *
 * @return Tiles out of order that can be put back in order.
 */
private fun shuffledTiles(): List<Int> {
    var tiles = solved
    while (tiles == solved) repeat(times = 150) {
        val empty = tiles.indexOf(element = 0)
        tiles = tiles.slide(cell = tiles.indices.filter { adjacent(one = it, other = empty) }.random(random = Random))
    }
    return tiles
}

/**
 * A game where numbered tiles on a board with one empty cell are slid, one at a time, until they are in order. The round ends when they are, scoring three hundred points less one for each move.
 *
 * @param modifier The [Modifier] to be applied to the root layout.
 * @param best The best score so far.
 * @param onScore Callback invoked with the score of a round when it ends.
 */
@Composable
fun SlidingTilesGame(
    modifier: Modifier = Modifier,
    best: Int = 0,
    onScore: (Int) -> Unit = {},
) {
    val musicPlayer = LocalMusicPlayer.current
    val typography = LocalTypography.current
    var tiles by remember { mutableStateOf(value = solved) }
    var moves by remember { mutableIntStateOf(value = 0) }
    var playing by remember { mutableStateOf(value = false) }
    var over by remember { mutableStateOf(value = false) }
    val score = if (playing || over) max(a = 0, b = FULL_SCORE - moves) else 0

    LoopingTrack(musicPlayer = musicPlayer, key = "sliding_tiles_music", track = AudioResource.Shuffle.path, playing = playing)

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
                repeat(times = BOARD_SIDE) { row ->
                    Row(horizontalArrangement = Arrangement.spacedBy(space = 8.dp)) {
                        repeat(times = BOARD_SIDE) { column ->
                            val cell = row * BOARD_SIDE + column
                            val tile = tiles[cell]
                            val cellModifier = Modifier
                                .testTag(tag = "sliding_tiles_cell_$cell")
                                .weight(weight = 1f)
                                .aspectRatio(ratio = 1f)
                            if (tile == 0) Box(modifier = cellModifier) else Card(
                                modifier = cellModifier.clickable(enabled = playing) {
                                    if (!adjacent(one = cell, other = tiles.indexOf(element = 0))) return@clickable
                                    tiles = tiles.slide(cell = cell)
                                    moves++
                                    if (tiles == solved) {
                                        playing = false
                                        over = true
                                        onScore(max(a = 0, b = FULL_SCORE - moves))
                                    }
                                },
                            ) {
                                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                    Text(text = tile.toString(), style = typography.headlineMedium)
                                }
                            }
                        }
                    }
                }
            }
        }
        GameStart(
            hint = "game_sliding_tiles_hint",
            over = over,
            playing = playing,
            onStart = {
                tiles = shuffledTiles()
                moves = 0
                over = false
                playing = true
            },
            onStop = {
                playing = false
                tiles = solved
                moves = 0
                over = false
            },
        )
    }
}

@PreviewLightDark
@Composable
private fun SlidingTilesGamePreview() = Preview {
    SlidingTilesGame()
}
