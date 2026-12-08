package com.app.builder.ui.component.game

import kotlin.math.max
import kotlin.math.min
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.tooling.preview.PreviewLightDark
import androidx.compose.ui.unit.dp
import com.app.builder.data.resource.AudioResource
import com.app.builder.ui.LocalColorScheme
import com.app.builder.ui.LocalMusicPlayer
import com.app.builder.ui.LocalShapes
import com.app.builder.ui.LocalSoundEffects
import com.app.builder.ui.Preview
import com.app.builder.ui.media.LoopingTrack
import com.app.builder.ui.media.rememberSound

/**
 * A block of the [StackerGame] tower.
 *
 * @property left The block's left edge as a fraction of the board's width.
 * @property width The block's width as a fraction of the board's width.
 */
private data class StackerBlock(val left: Float, val width: Float)

/** The height of a tower block. */
private val blockHeight = 28.dp

/**
 * A game where a block slides across the board and a tap drops it on the tower, with a sound. The part of the block that misses the tower is cut off, the round ends when the whole block misses, and each block dropped slides faster than the one before.
 *
 * @param modifier The [Modifier] to be applied to the root layout.
 * @param best The best score so far.
 * @param onScore Callback invoked with the score of a round when it ends.
 */
@Composable
fun StackerGame(
    modifier: Modifier = Modifier,
    best: Int = 0,
    onScore: (Int) -> Unit = {},
) {
    val musicPlayer = LocalMusicPlayer.current
    val soundEffects = LocalSoundEffects.current
    val playDrop = rememberSound(soundEffects = soundEffects, sound = AudioResource.Click.path)
    val colorScheme = LocalColorScheme.current
    val shapes = LocalShapes.current
    val base = remember { StackerBlock(left = 0.25f, width = 0.5f) }
    var tower by remember { mutableStateOf(value = listOf(base)) }
    var position by remember { mutableFloatStateOf(value = 0f) }
    var playing by remember { mutableStateOf(value = false) }
    var over by remember { mutableStateOf(value = false) }
    val score = tower.size - 1

    LaunchedEffect(key1 = playing, key2 = tower.size) {
        if (!playing) return@LaunchedEffect
        val limit = 1f - tower.last().width
        val speed = 0.4f + 0.04f * score
        var direction = 1f
        var last = withFrameMillis { it }
        position = 0f
        while (true) {
            val now = withFrameMillis { it }
            position += direction * speed * (now - last) / 1000f
            last = now
            if (position >= limit) {
                position = limit
                direction = -1f
            }
            if (position <= 0f) {
                position = 0f
                direction = 1f
            }
        }
    }

    LoopingTrack(musicPlayer = musicPlayer, key = "stacker_music", track = AudioResource.Groove.path, playing = playing)

    Column(
        modifier = modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(space = 16.dp),
    ) {
        GameStatus(score = score, best = max(a = best, b = if (over) score else 0))
        BoxWithConstraints(
            modifier = Modifier
                .testTag(tag = "stacker_board")
                .weight(weight = 1f)
                .fillMaxWidth()
                .clickable(enabled = playing, interactionSource = null, indication = null) {
                    playDrop()
                    val top = tower.last()
                    val left = max(a = position, b = top.left)
                    val right = min(a = position + top.width, b = top.left + top.width)
                    if (right - left < 0.01f) {
                        playing = false
                        over = true
                        onScore(score)
                    } else {
                        tower = tower + StackerBlock(left = left, width = right - left)
                    }
                },
        ) {
            val rows = max(a = (maxHeight / blockHeight).toInt() - 1, b = 2)
            val visible = tower.takeLast(n = rows)
            val hidden = tower.size - visible.size
            visible.forEachIndexed { index, block ->
                Box(
                    modifier = Modifier
                        .align(alignment = Alignment.BottomStart)
                        .offset(x = maxWidth * block.left, y = -(blockHeight * index))
                        .size(width = maxWidth * block.width, height = blockHeight)
                        .padding(all = 1.dp)
                        .background(color = if ((hidden + index) % 2 == 0) colorScheme.primary else colorScheme.secondary, shape = shapes.extraSmall)
                )
            }
            if (playing) Box(
                modifier = Modifier
                    .align(alignment = Alignment.BottomStart)
                    .offset(x = maxWidth * position, y = -(blockHeight * visible.size))
                    .size(width = maxWidth * tower.last().width, height = blockHeight)
                    .padding(all = 1.dp)
                    .background(color = colorScheme.tertiary, shape = shapes.extraSmall)
            )
        }
        GameStart(
            hint = "game_stacker_hint",
            over = over,
            playing = playing,
            onStart = {
                tower = listOf(base)
                over = false
                playing = true
            },
            onStop = {
                playing = false
                tower = listOf(base)
                over = false
            },
        )
    }
}

@PreviewLightDark
@Composable
private fun StackerGamePreview() = Preview {
    StackerGame()
}
