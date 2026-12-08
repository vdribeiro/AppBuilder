package com.app.builder.ui.component.game

import kotlin.math.max
import kotlinx.coroutines.delay
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.TouchApp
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
import com.app.builder.ui.Preview
import com.app.builder.ui.core.button.Fab
import com.app.builder.ui.core.button.FabSize
import com.app.builder.ui.core.image.Icon
import com.app.builder.ui.getTranslation
import com.app.builder.ui.media.LoopingTrack

/** The length of a round, in tenths of a second. */
private const val ROUND_TENTHS = 100

/**
 * A game counting how many times the punch button is clicked in a round of ten seconds, which starts after a countdown.
 *
 * @param modifier The [Modifier] to be applied to the root layout.
 * @param best The best score so far.
 * @param onScore Callback invoked with the score of a round when it ends.
 */
@Composable
fun PunchClickerGame(
    modifier: Modifier = Modifier,
    best: Int = 0,
    onScore: (Int) -> Unit = {},
) {
    val musicPlayer = LocalMusicPlayer.current
    val currentOnScore by rememberUpdatedState(newValue = onScore)
    var score by remember { mutableIntStateOf(value = 0) }
    var remaining by remember { mutableIntStateOf(value = ROUND_TENTHS) }
    var countdown by remember { mutableStateOf<Int?>(value = null) }
    var playing by remember { mutableStateOf(value = false) }
    var over by remember { mutableStateOf(value = false) }

    LaunchedEffect(key1 = playing) {
        if (!playing) return@LaunchedEffect
        remaining = ROUND_TENTHS
        while (remaining > 0) {
            delay(timeMillis = 100L)
            remaining--
        }
        currentOnScore(score)
        over = true
        playing = false
    }

    LoopingTrack(musicPlayer = musicPlayer, key = "punch_clicker_music", track = AudioResource.Sprint.path, playing = playing)

    Column(
        modifier = modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(space = 16.dp),
    ) {
        GameStatus(score = score, best = max(a = best, b = if (over) score else 0), time = "${remaining / 10}.${remaining % 10}")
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
            if (countdown == null) Fab(
                modifier = Modifier
                    .testTag(tag = "punch_clicker_button")
                    .size(size = 160.dp),
                size = FabSize.LARGE,
                onClick = { if (playing) score++ },
                content = { Icon(modifier = Modifier.size(size = 64.dp), imageVector = Icons.Default.TouchApp, contentDescription = getTranslation(key = "easter_egg_punch_clicker")) },
            )
        }
        GameStart(
            hint = "game_punch_clicker_hint",
            over = over,
            playing = playing || countdown != null,
            onStart = {
                score = 0
                over = false
                remaining = ROUND_TENTHS
                countdown = COUNTDOWN_START
            },
            onStop = {
                playing = false
                countdown = null
                score = 0
                remaining = ROUND_TENTHS
                over = false
            },
        )
    }
}

@PreviewLightDark
@Composable
private fun PunchClickerGamePreview() = Preview {
    PunchClickerGame()
}
