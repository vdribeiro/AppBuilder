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
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Backspace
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
import com.app.builder.data.resource.AudioResource
import com.app.builder.ui.LocalMusicPlayer
import com.app.builder.ui.LocalSoundEffects
import com.app.builder.ui.LocalTypography
import com.app.builder.ui.Preview
import com.app.builder.ui.core.card.Card
import com.app.builder.ui.core.image.Icon
import com.app.builder.ui.core.text.Text
import com.app.builder.ui.media.LoopingTrack
import com.app.builder.ui.media.rememberSound

/** The number of digits of the first reading, each reading after it being one digit longer. */
private const val FIRST_LENGTH = 3

/** The keypad key that deletes the digit typed last. */
private const val DELETE = -1

/** The keys of the keypad by row: a digit, [DELETE], or `null` leaving a gap. */
private val keypad = listOf(listOf(1, 2, 3), listOf(4, 5, 6), listOf(7, 8, 9), listOf(null, 0, DELETE))

/**
 * Builds a reading of random digits.
 *
 * @param length The number of digits.
 * @param previous A reading the new one must differ from.
 * @return The reading.
 */
private fun randomReading(length: Int, previous: String): String =
    generateSequence { (1..length).joinToString(separator = "") { Random.nextInt(until = 10).toString() } }.first { it != previous }

/**
 * A game where a meter shows a reading for a moment and the reading has to be typed back on a keypad, which has a key to delete the digit typed last. Every key sounds when pressed and so does a reading typed back. Each reading typed back scores a point and makes the next one a digit longer, and the round ends on the first wrong reading.
 *
 * @param modifier The [Modifier] to be applied to the root layout.
 * @param best The best score so far.
 * @param onScore Callback invoked with the score of a round when it ends.
 */
@Composable
fun MeterReadingGame(
    modifier: Modifier = Modifier,
    best: Int = 0,
    onScore: (Int) -> Unit = {},
) {
    val musicPlayer = LocalMusicPlayer.current
    val typography = LocalTypography.current
    val soundEffects = LocalSoundEffects.current
    val playKey = rememberSound(soundEffects = soundEffects, sound = AudioResource.Click.path)
    val playCorrect = rememberSound(soundEffects = soundEffects, sound = AudioResource.Catch.path)
    var reading by remember { mutableStateOf(value = "") }
    var typed by remember { mutableStateOf(value = "") }
    var showing by remember { mutableStateOf(value = false) }
    var score by remember { mutableIntStateOf(value = 0) }
    var playing by remember { mutableStateOf(value = false) }
    var over by remember { mutableStateOf(value = false) }

    LaunchedEffect(key1 = playing, key2 = reading) {
        if (!playing) return@LaunchedEffect
        typed = ""
        showing = true
        delay(timeMillis = 1000L + 350L * reading.length)
        showing = false
    }

    LoopingTrack(musicPlayer = musicPlayer, key = "meter_reading_music", track = AudioResource.Dial.path, playing = playing)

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
            Column(
                modifier = Modifier.widthIn(max = 300.dp),
                verticalArrangement = Arrangement.spacedBy(space = 8.dp),
            ) {
                Card(
                    modifier = Modifier
                        .testTag(tag = "meter_reading_display")
                        .fillMaxWidth()
                        .height(height = 72.dp),
                    selected = showing,
                ) {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        val shown = if (showing) reading else typed.padEnd(length = reading.length, padChar = '_')
                        Text(text = shown.toList().joinToString(separator = " "), style = typography.headlineMedium)
                    }
                }
                keypad.forEach { keys ->
                    Row(horizontalArrangement = Arrangement.spacedBy(space = 8.dp)) {
                        keys.forEach { key ->
                            val keyModifier = Modifier
                                .weight(weight = 1f)
                                .aspectRatio(ratio = 1.6f)
                            if (key == null) Box(modifier = keyModifier) else if (key == DELETE) Card(
                                modifier = keyModifier
                                    .testTag(tag = "meter_reading_key_delete")
                                    .clickable(enabled = playing && !showing && typed.isNotEmpty()) {
                                        playKey()
                                        typed = typed.dropLast(n = 1)
                                    },
                            ) {
                                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                    Icon(imageVector = Icons.AutoMirrored.Filled.Backspace)
                                }
                            } else Card(
                                modifier = keyModifier
                                    .testTag(tag = "meter_reading_key_$key")
                                    .clickable(enabled = playing && !showing && typed.length < reading.length) {
                                        playKey()
                                        val entered = typed + key
                                        typed = entered
                                        when {
                                            entered.length < reading.length -> Unit
                                            entered == reading -> {
                                                playCorrect()
                                                score++
                                                reading = randomReading(length = reading.length + 1, previous = reading)
                                            }

                                            else -> {
                                                playing = false
                                                over = true
                                                onScore(score)
                                            }
                                        }
                                    },
                            ) {
                                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                    Text(text = key.toString(), style = typography.titleLarge)
                                }
                            }
                        }
                    }
                }
            }
        }
        GameStart(
            hint = "game_meter_reading_hint",
            over = over,
            playing = playing,
            onStart = {
                score = 0
                typed = ""
                reading = randomReading(length = FIRST_LENGTH, previous = reading)
                over = false
                playing = true
            },
            onStop = {
                playing = false
                reading = ""
                typed = ""
                showing = false
                score = 0
                over = false
            },
        )
    }
}

@PreviewLightDark
@Composable
private fun MeterReadingGamePreview() = Preview {
    MeterReadingGame()
}
