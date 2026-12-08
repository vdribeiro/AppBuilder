package com.app.builder.ui.component.game

import kotlin.math.max
import kotlin.random.Random
import kotlin.time.TimeMark
import kotlinx.coroutines.delay
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.HourglassEmpty
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.tooling.preview.PreviewLightDark
import androidx.compose.ui.unit.dp
import com.app.builder.core.locale.markNow
import com.app.builder.data.resource.AudioResource
import com.app.builder.ui.LocalSoundEffects
import com.app.builder.ui.Preview
import com.app.builder.ui.core.card.Card
import com.app.builder.ui.core.image.Icon
import com.app.builder.ui.media.rememberSound

/** The score of an instant click, each millisecond taken to click taking a point off. */
private const val FULL_SCORE = 1000

/**
 * A game where an alarm sounds after a random wait and the click answering it scores more the sooner it comes: a thousand points less one for each millisecond. A click before the alarm ends the round without points.
 *
 * @param modifier The [Modifier] to be applied to the root layout.
 * @param best The best score so far.
 * @param onScore Callback invoked with the score of a round when it ends.
 */
@Composable
fun ReactionGame(
    modifier: Modifier = Modifier,
    best: Int = 0,
    onScore: (Int) -> Unit = {},
) {
    val soundEffects = LocalSoundEffects.current
    val playAlarm = rememberSound(soundEffects = soundEffects, sound = AudioResource.Alarm.path)
    var alarm by remember { mutableStateOf<TimeMark?>(value = null) }
    var score by remember { mutableIntStateOf(value = 0) }
    var playing by remember { mutableStateOf(value = false) }
    var over by remember { mutableStateOf(value = false) }

    LaunchedEffect(key1 = playing) {
        if (!playing) return@LaunchedEffect
        delay(timeMillis = Random.nextLong(from = 1500L, until = 4000L))
        alarm = markNow()
        playAlarm()
    }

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
            Card(
                modifier = Modifier
                    .testTag(tag = "reaction_alarm")
                    .widthIn(max = 280.dp)
                    .fillMaxWidth()
                    .aspectRatio(ratio = 1f)
                    .clickable(enabled = playing) {
                        score = alarm?.let { max(a = 0, b = FULL_SCORE - it.elapsedNow().inWholeMilliseconds.toInt()) } ?: 0
                        alarm = null
                        playing = false
                        over = true
                        onScore(score)
                    },
                selected = alarm != null,
            ) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    if (playing) Icon(modifier = Modifier.size(size = 96.dp), imageVector = if (alarm != null) Icons.Default.NotificationsActive else Icons.Default.HourglassEmpty)
                }
            }
        }
        GameStart(
            hint = "game_reaction_hint",
            over = over,
            playing = playing,
            onStart = {
                score = 0
                alarm = null
                over = false
                playing = true
            },
            onStop = {
                playing = false
                alarm = null
                score = 0
                over = false
            },
        )
    }
}

@PreviewLightDark
@Composable
private fun ReactionGamePreview() = Preview {
    ReactionGame()
}
