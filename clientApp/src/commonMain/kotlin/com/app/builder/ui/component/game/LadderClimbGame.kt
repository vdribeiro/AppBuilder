package com.app.builder.ui.component.game

import kotlin.math.max
import kotlin.math.min
import kotlin.random.Random
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.tooling.preview.PreviewLightDark
import androidx.compose.ui.unit.dp
import com.app.builder.ui.LocalColorScheme
import com.app.builder.ui.LocalShapes
import com.app.builder.ui.Preview
import com.app.builder.ui.core.card.Card
import com.app.builder.ui.core.image.Icon
import com.app.builder.ui.core.progress.ProgressIndicator

/** The number of rungs shown above the climber. */
private const val VISIBLE_RUNGS = 6

/** The time a rung climbed gives back, as a fraction of the time bar. */
private const val RUNG_TIME = 0.1f

/**
 * Builds the rungs above the climber, each on a random side.
 *
 * @return Whether each rung is on the left, the next one to climb first.
 */
private fun randomRungs(): List<Boolean> = List(size = VISIBLE_RUNGS) { Random.nextBoolean() }

/**
 * A game where the rungs of a ladder are on its left or its right and each is climbed by clicking its side. Each rung climbed plays a note, scores a point and gives back some of a time bar that drains faster as the score grows. The round ends on a click on the wrong side or when the time runs out.
 *
 * @param modifier The [Modifier] to be applied to the root layout.
 * @param best The best score so far.
 * @param onScore Callback invoked with the score of a round when it ends.
 */
@Composable
fun LadderClimbGame(
    modifier: Modifier = Modifier,
    best: Int = 0,
    onScore: (Int) -> Unit = {},
) {
    val colorScheme = LocalColorScheme.current
    val shapes = LocalShapes.current
    val currentOnScore by rememberUpdatedState(newValue = onScore)
    val playNotes = List(size = gameNotes.size) { rememberGameSound(key = "ladder_climb_note_$it", sound = gameNotes[it]) }
    var rungs by remember { mutableStateOf(value = randomRungs()) }
    var time by remember { mutableFloatStateOf(value = 1f) }
    var score by remember { mutableIntStateOf(value = 0) }
    var playing by remember { mutableStateOf(value = false) }
    var over by remember { mutableStateOf(value = false) }
    val climb: (Boolean) -> Unit = { left ->
        if (rungs.first() == left) {
            playNotes[score % playNotes.size]()
            score++
            time = min(a = 1f, b = time + RUNG_TIME)
            rungs = rungs.drop(n = 1) + Random.nextBoolean()
        } else {
            playing = false
            over = true
            onScore(score)
        }
    }

    LaunchedEffect(key1 = playing) {
        if (!playing) return@LaunchedEffect
        var last = withFrameMillis { it }
        while (true) {
            val now = withFrameMillis { it }
            time -= min(a = 0.5f, b = 0.15f + 0.01f * score) * (now - last) / 1000f
            last = now
            if (time <= 0f) {
                time = 0f
                playing = false
                over = true
                currentOnScore(score)
                break
            }
        }
    }

    Column(
        modifier = modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(space = 16.dp),
    ) {
        GameStatus(score = score, best = max(a = best, b = if (over) score else 0))
        ProgressIndicator(modifier = Modifier.fillMaxWidth(), progress = time, circular = false)
        Box(
            modifier = Modifier
                .weight(weight = 1f)
                .fillMaxWidth(),
            contentAlignment = Alignment.Center,
        ) {
            Column(
                modifier = Modifier
                    .testTag(tag = "ladder_climb_ladder")
                    .widthIn(max = 240.dp),
                verticalArrangement = Arrangement.spacedBy(space = 16.dp),
            ) {
                rungs.indices.reversed().forEach { index ->
                    val color = if (index == 0) colorScheme.tertiary else colorScheme.primary
                    Row {
                        listOf(true, false).forEach { left ->
                            Box(
                                modifier = Modifier
                                    .weight(weight = 1f)
                                    .height(height = 20.dp)
                                    .then(other = if (rungs[index] == left) Modifier.testTag(tag = "ladder_climb_rung_${index}_${if (left) "left" else "right"}") else Modifier)
                                    .background(color = if (rungs[index] == left) color else Color.Transparent, shape = shapes.extraSmall)
                            )
                        }
                    }
                }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(space = 8.dp)) {
            listOf(true, false).forEach { left ->
                Card(
                    modifier = Modifier
                        .testTag(tag = if (left) "ladder_climb_left" else "ladder_climb_right")
                        .weight(weight = 1f)
                        .height(height = 88.dp)
                        .clickable(enabled = playing) { climb(left) },
                ) {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Icon(modifier = Modifier.size(size = 40.dp), imageVector = if (left) Icons.Default.ChevronLeft else Icons.Default.ChevronRight)
                    }
                }
            }
        }
        GameStart(
            hint = "game_ladder_climb_hint",
            over = over,
            enabled = !playing,
            onStart = {
                score = 0
                time = 1f
                rungs = randomRungs()
                over = false
                playing = true
            },
        )
    }
}

@PreviewLightDark
@Composable
private fun LadderClimbGamePreview() = Preview {
    LadderClimbGame()
}
