package com.app.builder.ui.component.game

import kotlin.math.abs
import kotlin.math.max
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Lightbulb
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.PreviewLightDark
import androidx.compose.ui.unit.dp
import com.app.builder.data.resource.AudioResource
import com.app.builder.ui.LocalMusicPlayer
import com.app.builder.ui.Preview
import com.app.builder.ui.core.card.Card
import com.app.builder.ui.core.image.Icon
import com.app.builder.ui.media.LoopingTrack

/** The number of switches on each side of the box. */
private const val GRID_SIDE = 3

/** The score of a round before any flip. */
private const val FULL_SCORE = 100

/** The points each flip costs. */
private const val FLIP_PENALTY = 5

/** The number of switches flipped to scramble the box. */
private const val SCRAMBLE_FLIPS = 5

/** A box with every light on. */
private val allOn = List(size = GRID_SIDE * GRID_SIDE) { true }

/**
 * Flips a switch, which changes its light and the lights beside, above and below it.
 *
 * @param cell The cell of the switch.
 * @return The lights after the flip.
 */
private fun List<Boolean>.flip(cell: Int): List<Boolean> = mapIndexed { index, on ->
    val distance = abs(n = index % GRID_SIDE - cell % GRID_SIDE) + abs(n = index / GRID_SIDE - cell / GRID_SIDE)
    if (distance <= 1) !on else on
}

/**
 * Scrambles a box by flipping random switches of one with every light on, which leaves at least one light off.
 *
 * @return The scrambled lights.
 */
private fun randomLights(): List<Boolean> = allOn.indices.shuffled().take(n = SCRAMBLE_FLIPS).fold(initial = allOn) { lights, cell -> lights.flip(cell = cell) }

/**
 * A game where each switch of a box changes its own light and the ones next to it, and every light has to be turned on. The round ends when they are, scoring a hundred points less five for each flip.
 *
 * @param modifier The [Modifier] to be applied to the root layout.
 * @param best The best score so far.
 * @param onScore Callback invoked with the score of a round when it ends.
 */
@Composable
fun FuseBoxGame(
    modifier: Modifier = Modifier,
    best: Int = 0,
    onScore: (Int) -> Unit = {},
) {
    val musicPlayer = LocalMusicPlayer.current
    var lights by remember { mutableStateOf(value = allOn) }
    var flips by remember { mutableIntStateOf(value = 0) }
    var playing by remember { mutableStateOf(value = false) }
    var over by remember { mutableStateOf(value = false) }
    val score = if (playing || over) max(a = 0, b = FULL_SCORE - flips * FLIP_PENALTY) else 0

    LoopingTrack(musicPlayer = musicPlayer, key = "fuse_box_music", track = AudioResource.Calm.path, playing = playing)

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
                                    .testTag(tag = "fuse_box_cell_$cell")
                                    .weight(weight = 1f)
                                    .aspectRatio(ratio = 1f)
                                    .semantics { selected = lights[cell] }
                                    .clickable(enabled = playing) {
                                        lights = lights.flip(cell = cell)
                                        flips++
                                        if (lights == allOn) {
                                            playing = false
                                            over = true
                                            onScore(max(a = 0, b = FULL_SCORE - flips * FLIP_PENALTY))
                                        }
                                    },
                                selected = lights[cell],
                            ) {
                                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                    if (lights[cell]) Icon(modifier = Modifier.size(size = 40.dp), imageVector = Icons.Default.Lightbulb)
                                }
                            }
                        }
                    }
                }
            }
        }
        GameStart(
            hint = "game_fuse_box_hint",
            over = over,
            playing = playing,
            onStart = {
                lights = randomLights()
                flips = 0
                over = false
                playing = true
            },
            onStop = {
                playing = false
                lights = allOn
                flips = 0
                over = false
            },
        )
    }
}

@PreviewLightDark
@Composable
private fun FuseBoxGamePreview() = Preview {
    FuseBoxGame()
}
