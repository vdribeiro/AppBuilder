package com.app.builder.ui.component.game

import kotlinx.coroutines.delay
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.PreviewLightDark
import androidx.compose.ui.unit.dp
import com.app.builder.ui.LocalTypography
import com.app.builder.ui.Preview
import com.app.builder.ui.core.button.Button
import com.app.builder.ui.core.text.Text
import com.app.builder.ui.getTranslation

/**
 * The status line of a game, showing the score, the best score and optionally the time left.
 *
 * @param score The current score.
 * @param best The best score so far.
 * @param time The time left as text, or `null` to show none.
 */
@Composable
internal fun GameStatus(score: Int, best: Int, time: String? = null) {
    val typography = LocalTypography.current

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(modifier = Modifier.testTag(tag = "game_score"), text = "${getTranslation(key = "game_score")}: $score", style = typography.titleMedium)
        if (time != null) Text(text = "${getTranslation(key = "game_time")}: $time", style = typography.titleMedium)
        Text(text = "${getTranslation(key = "game_best")}: $best", style = typography.titleMedium)
    }
}

/**
 * The footer of a game, showing the game's hint, or that the game is over, and a button that starts a round, or stops the one being played.
 *
 * @param hint The translation key of the game's hint.
 * @param over Whether a round has just ended.
 * @param playing Whether a round is being played.
 * @param onStart Callback invoked when the button is clicked while no round is being played.
 * @param onStop Callback invoked when the button is clicked while a round is being played.
 */
@Composable
internal fun GameStart(hint: String, over: Boolean, playing: Boolean = false, onStart: () -> Unit, onStop: () -> Unit) {
    val typography = LocalTypography.current

    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(space = 8.dp),
    ) {
        Text(text = getTranslation(key = if (over) "game_over" else hint), textAlign = TextAlign.Center, style = typography.bodyLarge)
        Button(
            modifier = Modifier
                .testTag(tag = if (playing) "game_stop" else "game_start")
                .fillMaxWidth(),
            text = getTranslation(
                key = when {
                    playing -> "game_stop"
                    over -> "game_again"
                    else -> "game_start"
                }
            ),
            onClick = { if (playing) onStop() else onStart() },
        )
    }
}

/** The number a countdown starts at. */
internal const val COUNTDOWN_START = 3

/**
 * The countdown before a round, showing its number large and counting it down a second at a time.
 *
 * @param count The number to show, or `null` while there is no countdown.
 * @param onCount Callback invoked every second with the next number, or with `null` when the countdown is over.
 */
@Composable
internal fun GameCountdown(count: Int?, onCount: (Int?) -> Unit) {
    val typography = LocalTypography.current
    val currentOnCount by rememberUpdatedState(newValue = onCount)

    LaunchedEffect(key1 = count) {
        if (count == null) return@LaunchedEffect
        delay(timeMillis = 1000L)
        currentOnCount((count - 1).takeIf { it > 0 })
    }

    if (count != null) Text(modifier = Modifier.testTag(tag = "game_countdown"), text = count.toString(), style = typography.displayLarge)
}

@PreviewLightDark
@Composable
private fun GameStatusPreview() = Preview {
    GameStatus(score = 12, best = 30, time = "7.5")
}

@PreviewLightDark
@Composable
private fun GameStartPreview() = Preview {
    GameStart(hint = "Tap to start", over = false, onStart = {}, onStop = {})
}

@PreviewLightDark
@Composable
private fun GameCountdownPreview() = Preview {
    GameCountdown(count = COUNTDOWN_START, onCount = {})
}
