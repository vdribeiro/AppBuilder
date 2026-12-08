package com.app.builder.ui.component.game

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.random.Random
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Nfc
import androidx.compose.material.icons.filled.Smartphone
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
import com.app.builder.data.resource.AudioResource
import com.app.builder.ui.LocalMusicPlayer
import com.app.builder.ui.LocalSoundEffects
import com.app.builder.ui.Preview
import com.app.builder.ui.core.image.Icon
import com.app.builder.ui.media.LoopingTrack
import com.app.builder.ui.media.rememberSound

/**
 * A tag falling down the [TagCatcherGame] board.
 *
 * @property x The tag's center as a fraction of the board's width.
 * @property y The tag's top as a fraction of the board's height.
 */
private data class FallingTag(val x: Float, val y: Float)

/** The number of tags that can be missed before the round ends. */
private const val LIVES = 3

/** The height of the board where the phone catches tags, as a fraction of the board's height. */
private const val CATCH_LINE = 0.86f

/** The size of a falling tag. */
private val tagSize = 32.dp

/** The size of the phone. */
private val phoneSize = 56.dp

/**
 * A game where tags fall down the board and a phone following the pointer along the bottom catches them. Each tag caught scores a point and makes the next ones fall faster, and the round ends on the third tag missed.
 *
 * @param modifier The [Modifier] to be applied to the root layout.
 * @param best The best score so far.
 * @param onScore Callback invoked with the score of a round when it ends.
 */
@Composable
fun TagCatcherGame(
    modifier: Modifier = Modifier,
    best: Int = 0,
    onScore: (Int) -> Unit = {},
) {
    val musicPlayer = LocalMusicPlayer.current
    val currentOnScore by rememberUpdatedState(newValue = onScore)
    val soundEffects = LocalSoundEffects.current
    val playCatch = rememberSound(soundEffects = soundEffects, sound = AudioResource.Catch.path)
    val playMiss = rememberSound(soundEffects = soundEffects, sound = AudioResource.Miss.path)
    var tags by remember { mutableStateOf(value = emptyList<FallingTag>()) }
    var phone by remember { mutableFloatStateOf(value = 0.5f) }
    var score by remember { mutableIntStateOf(value = 0) }
    var misses by remember { mutableIntStateOf(value = 0) }
    var playing by remember { mutableStateOf(value = false) }
    var over by remember { mutableStateOf(value = false) }

    LoopingTrack(musicPlayer = musicPlayer, key = "tag_catcher_music", track = AudioResource.Groove.path, playing = playing)

    Column(
        modifier = modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(space = 16.dp),
    ) {
        GameStatus(score = score, best = max(a = best, b = if (over) score else 0))
        BoxWithConstraints(
            modifier = Modifier
                .testTag(tag = "tag_catcher_board")
                .weight(weight = 1f)
                .fillMaxWidth()
                .pointerInput(key1 = Unit) {
                    awaitPointerEventScope {
                        while (true) {
                            val position = awaitPointerEvent().changes.firstOrNull()?.position ?: continue
                            if (size.width > 0) phone = (position.x / size.width).coerceIn(minimumValue = 0f, maximumValue = 1f)
                        }
                    }
                },
        ) {
            val reach = (phoneSize / 2 + tagSize / 2) / maxWidth

            LaunchedEffect(key1 = playing, key2 = reach) {
                if (!playing) return@LaunchedEffect
                var last = withFrameMillis { it }
                var sinceSpawn = 0L
                while (true) {
                    val now = withFrameMillis { it }
                    val elapsed = now - last
                    last = now
                    sinceSpawn += elapsed
                    val fall = min(a = 1f, b = 0.35f + 0.02f * score) * elapsed / 1000f
                    val moved = tags.map { it.copy(y = it.y + fall) }
                    val caught = moved.filter { it.y >= CATCH_LINE && it.y < 1f && abs(x = it.x - phone) <= reach }
                    val missed = moved.filter { it.y >= 1f }
                    tags = moved - caught.toSet() - missed.toSet()
                    score += caught.size
                    misses += missed.size
                    if (missed.isNotEmpty()) playMiss() else if (caught.isNotEmpty()) playCatch()
                    if (misses >= LIVES) {
                        tags = emptyList()
                        playing = false
                        over = true
                        currentOnScore(score)
                        break
                    }
                    if (sinceSpawn >= max(a = 450L, b = 1100L - score * 25L)) {
                        sinceSpawn = 0L
                        tags = tags + FallingTag(x = 0.05f + Random.nextFloat() * 0.9f, y = 0f)
                    }
                }
            }

            Row(modifier = Modifier.align(alignment = Alignment.TopEnd)) {
                repeat(times = max(a = 0, b = LIVES - misses)) { Icon(modifier = Modifier.size(size = 20.dp), imageVector = Icons.Default.Favorite) }
            }
            tags.forEach { tag ->
                Icon(
                    modifier = Modifier
                        .offset(x = maxWidth * tag.x - tagSize / 2, y = maxHeight * tag.y)
                        .size(size = tagSize),
                    imageVector = Icons.Default.Nfc,
                )
            }
            Icon(
                modifier = Modifier
                    .offset(x = maxWidth * phone - phoneSize / 2, y = maxHeight * CATCH_LINE)
                    .size(size = phoneSize),
                imageVector = Icons.Default.Smartphone,
            )
        }
        GameStart(
            hint = "game_tag_catcher_hint",
            over = over,
            playing = playing,
            onStart = {
                tags = emptyList()
                score = 0
                misses = 0
                over = false
                playing = true
            },
            onStop = {
                playing = false
                tags = emptyList()
                score = 0
                misses = 0
                over = false
            },
        )
    }
}

@PreviewLightDark
@Composable
private fun TagCatcherGamePreview() = Preview {
    TagCatcherGame()
}
