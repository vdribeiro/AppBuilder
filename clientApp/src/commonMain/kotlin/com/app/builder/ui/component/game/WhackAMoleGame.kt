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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Build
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
import com.app.builder.ui.LocalMusicPlayer
import com.app.builder.ui.LocalSoundEffects
import com.app.builder.ui.Preview
import com.app.builder.ui.core.card.Card
import com.app.builder.ui.core.image.Icon
import com.app.builder.ui.media.LoopingTrack
import com.app.builder.ui.media.rememberSound

/** The length of a round, in seconds. */
private const val ROUND_SECONDS = 30

/** The number of cells on each side of the grid. */
private const val GRID_SIDE = 3

/**
 * A game where one cell of a grid breaks at a time and clicking it before the next one breaks fixes it and scores a point. A round starts after a countdown and lasts thirty seconds, and cells break faster as the score grows.
 *
 * @param modifier The [Modifier] to be applied to the root layout.
 * @param best The best score so far.
 * @param onScore Callback invoked with the score of a round when it ends.
 */
@Composable
fun WhackAMoleGame(
    modifier: Modifier = Modifier,
    best: Int = 0,
    onScore: (Int) -> Unit = {},
) {
    val musicPlayer = LocalMusicPlayer.current
    val currentOnScore by rememberUpdatedState(newValue = onScore)
    val soundEffects = LocalSoundEffects.current
    val playHit = rememberSound(soundEffects = soundEffects, sound = AudioResource.Catch.path)
    var score by remember { mutableIntStateOf(value = 0) }
    var remaining by remember { mutableIntStateOf(value = ROUND_SECONDS) }
    var broken by remember { mutableStateOf<Int?>(value = null) }
    var countdown by remember { mutableStateOf<Int?>(value = null) }
    var playing by remember { mutableStateOf(value = false) }
    var over by remember { mutableStateOf(value = false) }

    LaunchedEffect(key1 = playing) {
        if (!playing) return@LaunchedEffect
        remaining = ROUND_SECONDS
        while (remaining > 0) {
            delay(timeMillis = 1000L)
            remaining--
        }
        currentOnScore(score)
        broken = null
        over = true
        playing = false
    }
    LaunchedEffect(key1 = playing) {
        if (!playing) return@LaunchedEffect
        var previous = -1
        while (true) {
            val next = generateSequence { Random.nextInt(until = GRID_SIDE * GRID_SIDE) }.first { it != previous }
            previous = next
            broken = next
            delay(timeMillis = max(a = 350L, b = 900L - score * 20L))
        }
    }

    LoopingTrack(musicPlayer = musicPlayer, key = "whack_a_mole_music", track = AudioResource.Mayhem.path, playing = playing)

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
                    if (it == null) playing = true
                },
            )
            if (countdown == null) Column(
                modifier = Modifier.widthIn(max = 360.dp),
                verticalArrangement = Arrangement.spacedBy(space = 8.dp),
            ) {
                repeat(times = GRID_SIDE) { row ->
                    Row(horizontalArrangement = Arrangement.spacedBy(space = 8.dp)) {
                        repeat(times = GRID_SIDE) { column ->
                            val cell = row * GRID_SIDE + column
                            Card(
                                modifier = Modifier
                                    .testTag(tag = "whack_a_mole_cell_$cell")
                                    .weight(weight = 1f)
                                    .aspectRatio(ratio = 1f)
                                    .clickable(enabled = playing) {
                                        if (broken == cell) {
                                            playHit()
                                            score++
                                            broken = null
                                        }
                                    },
                                selected = broken == cell,
                            ) {
                                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                    if (broken == cell) Icon(modifier = Modifier.size(size = 40.dp), imageVector = Icons.Default.Build)
                                }
                            }
                        }
                    }
                }
            }
        }
        GameStart(
            hint = "game_whack_a_mole_hint",
            over = over,
            playing = playing || countdown != null,
            onStart = {
                score = 0
                over = false
                remaining = ROUND_SECONDS
                countdown = COUNTDOWN_START
            },
            onStop = {
                playing = false
                countdown = null
                broken = null
                score = 0
                remaining = ROUND_SECONDS
                over = false
            },
        )
    }
}

@PreviewLightDark
@Composable
private fun WhackAMoleGamePreview() = Preview {
    WhackAMoleGame()
}
