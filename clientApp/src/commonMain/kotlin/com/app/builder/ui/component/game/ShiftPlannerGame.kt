package com.app.builder.ui.component.game

import kotlin.math.max
import kotlin.random.Random
import kotlinx.coroutines.delay
import androidx.compose.foundation.background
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.tooling.preview.PreviewLightDark
import androidx.compose.ui.unit.dp
import com.app.builder.ui.LocalColorScheme
import com.app.builder.ui.LocalShapes
import com.app.builder.ui.Preview

/** The number of cells on each row of the board. */
private const val COLUMNS = 6

/** The number of rows of the board. */
private const val ROWS = 8

/**
 * A shift falling down the [ShiftPlannerGame] board, lying on a row.
 *
 * @property row The row the shift is on, the top one being `0`.
 * @property column The column of the shift's first cell.
 * @property length The number of cells the shift covers.
 */
private data class Shift(val row: Int, val column: Int, val length: Int) {
    /** The indexes of the cells the shift covers. */
    val cells: List<Int> get() = (column until column + length).map { row * COLUMNS + it }
}

/**
 * Builds a shift of one to three cells on the top row, at a random column.
 *
 * @return The shift.
 */
private fun randomShift(): Shift {
    val length = Random.nextInt(from = 1, until = 4)
    return Shift(row = 0, column = Random.nextInt(until = COLUMNS - length + 1), length = length)
}

/**
 * A game where shifts of one to three cells fall down the board and clicking a column moves the falling shift there. A row with every cell covered clears and scores a point, shifts fall faster as the score grows, and the round ends when a new shift has no room at the top.
 *
 * @param modifier The [Modifier] to be applied to the root layout.
 * @param best The best score so far.
 * @param onScore Callback invoked with the score of a round when it ends.
 */
@Composable
fun ShiftPlannerGame(
    modifier: Modifier = Modifier,
    best: Int = 0,
    onScore: (Int) -> Unit = {},
) {
    val colorScheme = LocalColorScheme.current
    val shapes = LocalShapes.current
    val currentOnScore by rememberUpdatedState(newValue = onScore)
    var covered by remember { mutableStateOf(value = emptySet<Int>()) }
    var shift by remember { mutableStateOf<Shift?>(value = null) }
    var score by remember { mutableIntStateOf(value = 0) }
    var playing by remember { mutableStateOf(value = false) }
    var over by remember { mutableStateOf(value = false) }

    LaunchedEffect(key1 = playing) {
        if (!playing) return@LaunchedEffect
        while (true) {
            delay(timeMillis = max(a = 120L, b = 500L - score * 20L))
            val falling = shift ?: break
            val lower = falling.copy(row = falling.row + 1)
            if (lower.row < ROWS && lower.cells.none { it in covered }) {
                shift = lower
                continue
            }
            val settled = covered + falling.cells
            val full = (0 until ROWS).filter { row -> (0 until COLUMNS).all { row * COLUMNS + it in settled } }
            covered = settled
                .filter { it / COLUMNS !in full }
                .map { cell -> cell + COLUMNS * full.count { it > cell / COLUMNS } }
                .toSet()
            score += full.size
            val next = randomShift()
            if (next.cells.any { it in covered }) {
                shift = null
                playing = false
                over = true
                currentOnScore(score)
                break
            }
            shift = next
        }
    }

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
                modifier = Modifier.widthIn(max = 264.dp),
                verticalArrangement = Arrangement.spacedBy(space = 2.dp),
            ) {
                val falling = shift?.cells.orEmpty()
                repeat(times = ROWS) { row ->
                    Row(horizontalArrangement = Arrangement.spacedBy(space = 2.dp)) {
                        repeat(times = COLUMNS) { column ->
                            val cell = row * COLUMNS + column
                            val color = when (cell) {
                                in falling -> colorScheme.tertiary
                                in covered -> colorScheme.primary
                                else -> colorScheme.surfaceVariant
                            }
                            Box(
                                modifier = Modifier
                                    .testTag(tag = "shift_planner_cell_$cell")
                                    .weight(weight = 1f)
                                    .aspectRatio(ratio = 1f)
                                    .background(color = color, shape = shapes.extraSmall)
                                    .clickable(enabled = playing, interactionSource = null, indication = null) {
                                        val moved = shift?.let { it.copy(column = column.coerceAtMost(maximumValue = COLUMNS - it.length)) } ?: return@clickable
                                        if (moved.cells.none { it in covered }) shift = moved
                                    },
                            )
                        }
                    }
                }
            }
        }
        GameStart(
            hint = "game_shift_planner_hint",
            over = over,
            enabled = !playing,
            onStart = {
                covered = emptySet()
                shift = randomShift()
                score = 0
                over = false
                playing = true
            },
        )
    }
}

@PreviewLightDark
@Composable
private fun ShiftPlannerGamePreview() = Preview {
    ShiftPlannerGame()
}
