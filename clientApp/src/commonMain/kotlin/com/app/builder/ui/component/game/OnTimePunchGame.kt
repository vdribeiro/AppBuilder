package com.app.builder.ui.component.game

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.random.Random
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.tooling.preview.PreviewLightDark
import androidx.compose.ui.unit.dp
import com.app.builder.data.resource.AudioResource
import com.app.builder.ui.LocalColorScheme
import com.app.builder.ui.LocalMusicPlayer
import com.app.builder.ui.LocalSoundEffects
import com.app.builder.ui.Preview
import com.app.builder.ui.media.LoopingTrack
import com.app.builder.ui.media.rememberSound

/** How far from the middle of the mark the hand can be for a click to count, in degrees. */
private const val TOLERANCE = 14f

/**
 * A game where a hand sweeps round a clock and a click scores a point when the hand is on the mark. Each point moves the mark and speeds the hand up, and the round ends on the first click off the mark.
 *
 * @param modifier The [Modifier] to be applied to the root layout.
 * @param best The best score so far.
 * @param onScore Callback invoked with the score of a round when it ends.
 */
@Composable
fun OnTimePunchGame(
    modifier: Modifier = Modifier,
    best: Int = 0,
    onScore: (Int) -> Unit = {},
) {
    val musicPlayer = LocalMusicPlayer.current
    val colorScheme = LocalColorScheme.current
    val soundEffects = LocalSoundEffects.current
    val playPunch = rememberSound(soundEffects = soundEffects, sound = AudioResource.Click.path)
    var angle by remember { mutableFloatStateOf(value = 0f) }
    var target by remember { mutableFloatStateOf(value = 90f) }
    var score by remember { mutableIntStateOf(value = 0) }
    var playing by remember { mutableStateOf(value = false) }
    var over by remember { mutableStateOf(value = false) }

    LaunchedEffect(key1 = playing, key2 = score) {
        if (!playing) return@LaunchedEffect
        val speed = min(a = 540f, b = 150f + 15f * score)
        var last = withFrameMillis { it }
        while (true) {
            val now = withFrameMillis { it }
            angle = (angle + speed * (now - last) / 1000f) % 360f
            last = now
        }
    }

    LoopingTrack(musicPlayer = musicPlayer, key = "on_time_punch_music", track = AudioResource.Groove.path, playing = playing)

    Column(
        modifier = modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(space = 16.dp),
    ) {
        GameStatus(score = score, best = max(a = best, b = if (over) score else 0))
        Box(
            modifier = Modifier
                .testTag(tag = "on_time_punch_clock")
                .weight(weight = 1f)
                .fillMaxWidth()
                .clickable(enabled = playing, interactionSource = null, indication = null) {
                    playPunch()
                    val distance = abs(x = (angle - target + 540f) % 360f - 180f)
                    if (distance <= TOLERANCE) {
                        score++
                        target = (target + 90f + Random.nextFloat() * 180f) % 360f
                    } else {
                        playing = false
                        over = true
                        onScore(score)
                    }
                },
            contentAlignment = Alignment.Center,
        ) {
            Canvas(
                modifier = Modifier
                    .widthIn(max = 320.dp)
                    .fillMaxWidth()
                    .aspectRatio(ratio = 1f),
            ) {
                val markWidth = 14.dp.toPx()
                val radius = size.minDimension / 2f - markWidth
                val radians = angle * PI.toFloat() / 180f
                drawCircle(color = colorScheme.secondary, radius = radius, style = Stroke(width = 3.dp.toPx()))
                drawArc(
                    color = colorScheme.tertiary,
                    startAngle = target - 90f - TOLERANCE,
                    sweepAngle = TOLERANCE * 2f,
                    useCenter = false,
                    topLeft = Offset(x = center.x - radius, y = center.y - radius),
                    size = Size(width = radius * 2f, height = radius * 2f),
                    style = Stroke(width = markWidth),
                )
                drawLine(
                    color = colorScheme.primary,
                    start = center,
                    end = Offset(x = center.x + radius * sin(x = radians), y = center.y - radius * cos(x = radians)),
                    strokeWidth = 6.dp.toPx(),
                    cap = StrokeCap.Round,
                )
                drawCircle(color = colorScheme.primary, radius = 8.dp.toPx())
            }
        }
        GameStart(
            hint = "game_on_time_punch_hint",
            over = over,
            playing = playing,
            onStart = {
                score = 0
                angle = 0f
                target = 90f
                over = false
                playing = true
            },
            onStop = {
                playing = false
                score = 0
                angle = 0f
                target = 90f
                over = false
            },
        )
    }
}

@PreviewLightDark
@Composable
private fun OnTimePunchGamePreview() = Preview {
    OnTimePunchGame()
}
