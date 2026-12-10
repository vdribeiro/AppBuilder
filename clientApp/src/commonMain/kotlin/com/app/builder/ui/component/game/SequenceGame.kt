package com.app.builder.ui.component.game

import kotlin.math.max
import kotlin.random.Random
import kotlinx.coroutines.delay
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
import com.app.builder.data.resource.AudioResource
import com.app.builder.ui.LocalSoundEffects
import com.app.builder.ui.Preview
import com.app.builder.ui.core.card.Card
import com.app.builder.ui.media.rememberSound

/** The number of cells on each side of the grid. */
private const val GRID_SIDE = 3

/** The note of each cell of the grid. */
private val notes = listOf(
    AudioResource.Note0, AudioResource.Note1, AudioResource.Note2,
    AudioResource.Note3, AudioResource.Note4, AudioResource.Note5,
    AudioResource.Note6, AudioResource.Note7, AudioResource.Note8,
)

/**
 * A game where the cells of a grid light up, each with its own note, in a sequence that has to be repeated by clicking them in the same order. Each sequence repeated scores a point and adds a cell to the next one, and the round ends on the first wrong cell.
 *
 * @param modifier The [Modifier] to be applied to the root layout.
 * @param best The best score so far.
 * @param onScore Callback invoked with the score of a round when it ends.
 */
@Composable
fun SequenceGame(
    modifier: Modifier = Modifier,
    best: Int = 0,
    onScore: (Int) -> Unit = {},
) {
    val currentOnScore by rememberUpdatedState(newValue = onScore)
    val soundEffects = LocalSoundEffects.current
    val playNotes = List(size = GRID_SIDE * GRID_SIDE) { rememberSound(soundEffects = soundEffects, sound = notes[it].path) }
    var sequence by remember { mutableStateOf(value = emptyList<Int>()) }
    var position by remember { mutableIntStateOf(value = 0) }
    var lit by remember { mutableStateOf<Int?>(value = null) }
    var pressed by remember { mutableStateOf<Int?>(value = null) }
    var presses by remember { mutableIntStateOf(value = 0) }
    var accepting by remember { mutableStateOf(value = false) }
    var score by remember { mutableIntStateOf(value = 0) }
    var playing by remember { mutableStateOf(value = false) }
    var over by remember { mutableStateOf(value = false) }

    LaunchedEffect(key1 = playing, key2 = sequence.size) {
        if (!playing) return@LaunchedEffect
        accepting = false
        delay(timeMillis = if (sequence.size == 1) 500L else 1_000L)
        sequence.forEach { cell ->
            lit = cell
            playNotes[cell]()
            delay(timeMillis = 450L)
            lit = null
            delay(timeMillis = 150L)
        }
        position = 0
        accepting = true
    }
    LaunchedEffect(key1 = presses) {
        if (pressed == null) return@LaunchedEffect
        delay(timeMillis = 150L)
        pressed = null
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
                modifier = Modifier.widthIn(max = 360.dp),
                verticalArrangement = Arrangement.spacedBy(space = 8.dp),
            ) {
                repeat(times = GRID_SIDE) { row ->
                    Row(horizontalArrangement = Arrangement.spacedBy(space = 8.dp)) {
                        repeat(times = GRID_SIDE) { column ->
                            val cell = row * GRID_SIDE + column
                            Card(
                                modifier = Modifier
                                    .testTag(tag = "sequence_cell_$cell")
                                    .weight(weight = 1f)
                                    .aspectRatio(ratio = 1f)
                                    .clickable(enabled = accepting) {
                                        pressed = cell
                                        presses++
                                        playNotes[cell]()
                                        when {
                                            cell != sequence[position] -> {
                                                accepting = false
                                                playing = false
                                                over = true
                                                currentOnScore(score)
                                            }

                                            position == sequence.lastIndex -> {
                                                accepting = false
                                                score = sequence.size
                                                sequence = sequence + Random.nextInt(until = GRID_SIDE * GRID_SIDE)
                                            }

                                            else -> position++
                                        }
                                    },
                                selected = lit == cell || pressed == cell,
                            ) {
                                Box(modifier = Modifier.fillMaxSize())
                            }
                        }
                    }
                }
            }
        }
        GameStart(
            hint = "game_sequence_hint",
            over = over,
            playing = playing,
            onStart = {
                score = 0
                sequence = listOf(Random.nextInt(until = GRID_SIDE * GRID_SIDE))
                over = false
                playing = true
            },
            onStop = {
                playing = false
                sequence = emptyList()
                position = 0
                lit = null
                pressed = null
                accepting = false
                score = 0
                over = false
            },
        )
    }
}

@PreviewLightDark
@Composable
private fun SequenceGamePreview() = Preview {
    SequenceGame()
}
