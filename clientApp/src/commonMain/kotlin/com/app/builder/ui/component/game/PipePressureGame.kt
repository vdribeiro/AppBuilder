package com.app.builder.ui.component.game

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.sin
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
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
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.tooling.preview.PreviewLightDark
import androidx.compose.ui.unit.dp
import com.app.builder.ui.LocalColorScheme
import com.app.builder.ui.LocalShapes
import com.app.builder.ui.Preview

/** The pressure and the middle of the zone at the start of a round, as fractions of the gauge. */
private const val MIDDLE = 0.5f

/** How far the zone reaches from its middle at the start of a round, as a fraction of the gauge. */
private const val FIRST_REACH = 0.2f

/** The least the zone reaches from its middle, as a fraction of the gauge. */
private const val LEAST_REACH = 0.08f

/** The thickness of the gauge's needle. */
private val needleHeight = 4.dp

/**
 * A game where the pressure of a gauge builds on its own and holding the board releases it. The needle has to stay inside a zone that moves up and down and narrows, while the pressure changes faster as time passes. The round ends when the needle leaves the zone, scoring a point for each second it lasted.
 *
 * @param modifier The [Modifier] to be applied to the root layout.
 * @param best The best score so far.
 * @param onScore Callback invoked with the score of a round when it ends.
 */
@Composable
fun PipePressureGame(
    modifier: Modifier = Modifier,
    best: Int = 0,
    onScore: (Int) -> Unit = {},
) {
    val colorScheme = LocalColorScheme.current
    val shapes = LocalShapes.current
    val currentOnScore by rememberUpdatedState(newValue = onScore)
    var pressure by remember { mutableFloatStateOf(value = MIDDLE) }
    var zone by remember { mutableFloatStateOf(value = MIDDLE) }
    var reach by remember { mutableFloatStateOf(value = FIRST_REACH) }
    var holding by remember { mutableStateOf(value = false) }
    var score by remember { mutableIntStateOf(value = 0) }
    var playing by remember { mutableStateOf(value = false) }
    var over by remember { mutableStateOf(value = false) }

    LaunchedEffect(key1 = playing) {
        if (!playing) return@LaunchedEffect
        var elapsed = 0L
        var last = withFrameMillis { it }
        while (true) {
            val now = withFrameMillis { it }
            val step = (now - last) / 1000f
            elapsed += now - last
            last = now
            val seconds = elapsed / 1000f
            val speed = 0.3f + 0.015f * seconds
            zone = MIDDLE + 0.25f * sin(x = seconds * 0.8f)
            reach = max(a = LEAST_REACH, b = FIRST_REACH - 0.004f * seconds)
            pressure = (pressure + (if (holding) -1.4f * speed else speed) * step).coerceIn(minimumValue = 0f, maximumValue = 1f)
            score = seconds.toInt()
            if (abs(x = pressure - zone) > reach) {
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
        Box(
            modifier = Modifier
                .testTag(tag = "pipe_pressure_board")
                .weight(weight = 1f)
                .fillMaxWidth()
                .pointerInput(key1 = Unit) {
                    awaitEachGesture {
                        awaitFirstDown(requireUnconsumed = false)
                        holding = true
                        waitForUpOrCancellation()
                        holding = false
                    }
                },
            contentAlignment = Alignment.Center,
        ) {
            BoxWithConstraints(
                modifier = Modifier
                    .width(width = 96.dp)
                    .fillMaxHeight()
                    .background(color = colorScheme.surfaceVariant, shape = shapes.small),
            ) {
                Box(
                    modifier = Modifier
                        .align(alignment = Alignment.TopStart)
                        .offset(y = maxHeight * (1f - zone - reach))
                        .size(width = maxWidth, height = maxHeight * (reach * 2f))
                        .background(color = colorScheme.secondaryContainer, shape = shapes.small)
                )
                Box(
                    modifier = Modifier
                        .align(alignment = Alignment.TopStart)
                        .offset(y = (maxHeight - needleHeight) * (1f - pressure))
                        .size(width = maxWidth, height = needleHeight)
                        .background(color = colorScheme.primary, shape = shapes.extraSmall)
                )
            }
        }
        GameStart(
            hint = "game_pipe_pressure_hint",
            over = over,
            enabled = !playing,
            onStart = {
                pressure = MIDDLE
                zone = MIDDLE
                reach = FIRST_REACH
                holding = false
                score = 0
                over = false
                playing = true
            },
        )
    }
}

@PreviewLightDark
@Composable
private fun PipePressureGamePreview() = Preview {
    PipePressureGame()
}
