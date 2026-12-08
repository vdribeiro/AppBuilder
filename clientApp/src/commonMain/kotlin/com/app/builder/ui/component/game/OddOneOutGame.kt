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
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.LocationOff
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MicOff
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.NotificationsOff
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material.icons.filled.VideocamOff
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material.icons.filled.WifiOff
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
import androidx.compose.ui.graphics.vector.ImageVector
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

/**
 * A board of the [OddOneOutGame].
 *
 * @property common The icon on every cell but one.
 * @property odd The icon on the odd cell.
 * @property oddCell The index of the odd cell.
 */
private data class OddBoard(val common: ImageVector, val odd: ImageVector, val oddCell: Int)

/** The pairs of icons that look alike, one filling the board and the other being the odd one. */
private val lookalikes = listOf(
    Icons.Default.Lock to Icons.Default.LockOpen,
    Icons.Default.Notifications to Icons.Default.NotificationsOff,
    Icons.Default.Visibility to Icons.Default.VisibilityOff,
    Icons.Default.Wifi to Icons.Default.WifiOff,
    Icons.Default.Cloud to Icons.Default.CloudOff,
    Icons.Default.Mic to Icons.Default.MicOff,
    Icons.Default.Videocam to Icons.Default.VideocamOff,
    Icons.Default.LocationOn to Icons.Default.LocationOff,
)

/** The length of a round, in seconds. */
private const val ROUND_SECONDS = 30

/** The seconds a click on a common cell takes off the round. */
private const val MISS_PENALTY = 2

/** The number of cells on each side of the board. */
private const val BOARD_SIDE = 4

/**
 * Builds a board from a random pair of lookalike icons, either one being the odd one, on a random cell.
 *
 * @return The board.
 */
private fun randomBoard(): OddBoard {
    val pair = lookalikes.random(random = Random)
    val swapped = Random.nextBoolean()
    return OddBoard(
        common = if (swapped) pair.second else pair.first,
        odd = if (swapped) pair.first else pair.second,
        oddCell = Random.nextInt(until = BOARD_SIDE * BOARD_SIDE),
    )
}

/**
 * A game where every cell of a board shows the same icon but one, and clicking the odd one sounds, scores a point and deals a new board. A round starts after a countdown and lasts thirty seconds, and a click on any other cell takes two seconds off it.
 *
 * @param modifier The [Modifier] to be applied to the root layout.
 * @param best The best score so far.
 * @param onScore Callback invoked with the score of a round when it ends.
 */
@Composable
fun OddOneOutGame(
    modifier: Modifier = Modifier,
    best: Int = 0,
    onScore: (Int) -> Unit = {},
) {
    val musicPlayer = LocalMusicPlayer.current
    val currentOnScore by rememberUpdatedState(newValue = onScore)
    val soundEffects = LocalSoundEffects.current
    val playFound = rememberSound(soundEffects = soundEffects, sound = AudioResource.Catch.path)
    var board by remember { mutableStateOf<OddBoard?>(value = null) }
    var score by remember { mutableIntStateOf(value = 0) }
    var remaining by remember { mutableIntStateOf(value = ROUND_SECONDS) }
    var countdown by remember { mutableStateOf<Int?>(value = null) }
    var playing by remember { mutableStateOf(value = false) }
    var over by remember { mutableStateOf(value = false) }

    LaunchedEffect(key1 = playing) {
        if (!playing) return@LaunchedEffect
        while (remaining > 0) {
            delay(timeMillis = 1000L)
            remaining = max(a = 0, b = remaining - 1)
        }
        currentOnScore(score)
        board = null
        over = true
        playing = false
    }

    LoopingTrack(musicPlayer = musicPlayer, key = "odd_one_out_music", track = AudioResource.Hunt.path, playing = playing)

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
                    if (it == null) {
                        board = randomBoard()
                        playing = true
                    }
                },
            )
            if (countdown == null) Column(
                modifier = Modifier.widthIn(max = 360.dp),
                verticalArrangement = Arrangement.spacedBy(space = 8.dp),
            ) {
                repeat(times = BOARD_SIDE) { row ->
                    Row(horizontalArrangement = Arrangement.spacedBy(space = 8.dp)) {
                        repeat(times = BOARD_SIDE) { column ->
                            val cell = row * BOARD_SIDE + column
                            Card(
                                modifier = Modifier
                                    .testTag(tag = "odd_one_out_cell_$cell")
                                    .weight(weight = 1f)
                                    .aspectRatio(ratio = 1f)
                                    .clickable(enabled = playing) {
                                        if (board?.oddCell == cell) {
                                            playFound()
                                            score++
                                            board = randomBoard()
                                        } else {
                                            remaining = max(a = 0, b = remaining - MISS_PENALTY)
                                        }
                                    },
                            ) {
                                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                    board?.let { Icon(modifier = Modifier.size(size = 32.dp), imageVector = if (it.oddCell == cell) it.odd else it.common) }
                                }
                            }
                        }
                    }
                }
            }
        }
        GameStart(
            hint = "game_odd_one_out_hint",
            over = over,
            playing = playing || countdown != null,
            onStart = {
                score = 0
                remaining = ROUND_SECONDS
                over = false
                countdown = COUNTDOWN_START
            },
            onStop = {
                playing = false
                countdown = null
                board = null
                score = 0
                remaining = ROUND_SECONDS
                over = false
            },
        )
    }
}

@PreviewLightDark
@Composable
private fun OddOneOutGamePreview() = Preview {
    OddOneOutGame()
}
