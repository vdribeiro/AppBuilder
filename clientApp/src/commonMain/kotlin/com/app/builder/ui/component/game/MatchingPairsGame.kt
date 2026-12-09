package com.app.builder.ui.component.game

import kotlin.math.max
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
import androidx.compose.material.icons.automirrored.filled.Assignment
import androidx.compose.material.icons.filled.Apartment
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Inventory2
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Nfc
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Schedule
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

/** The icons to pair, each on two cards. */
private val pairIcons = listOf(
    Icons.Default.Apartment,
    Icons.Default.Build,
    Icons.AutoMirrored.Filled.Assignment,
    Icons.Default.Nfc,
    Icons.Default.Person,
    Icons.Default.Inventory2,
    Icons.Default.LocationOn,
    Icons.Default.Schedule,
)

/** The number of cards on each row. */
private const val COLUMNS = 4

/** The score of a round without wrong pairs. */
private const val FULL_SCORE = 100

/** The points a wrong pair costs. */
private const val MISS_PENALTY = 4

/**
 * A game where face-down cards hide pairs of icons and two cards are turned at a time: a pair stays face up with a sound, any other two turn back. The round ends when every pair is found, scoring a hundred points less four for each wrong pair.
 *
 * @param modifier The [Modifier] to be applied to the root layout.
 * @param best The best score so far.
 * @param onScore Callback invoked with the score of a round when it ends.
 */
@Composable
fun MatchingPairsGame(
    modifier: Modifier = Modifier,
    best: Int = 0,
    onScore: (Int) -> Unit = {},
) {
    val musicPlayer = LocalMusicPlayer.current
    val currentOnScore by rememberUpdatedState(newValue = onScore)
    val soundEffects = LocalSoundEffects.current
    val playPair = rememberSound(soundEffects = soundEffects, sound = AudioResource.Catch.path)
    var deck by remember { mutableStateOf(value = emptyList<Int>()) }
    var first by remember { mutableStateOf<Int?>(value = null) }
    var second by remember { mutableStateOf<Int?>(value = null) }
    var matched by remember { mutableStateOf(value = emptySet<Int>()) }
    var misses by remember { mutableIntStateOf(value = 0) }
    var playing by remember { mutableStateOf(value = false) }
    var over by remember { mutableStateOf(value = false) }
    val score = if (playing || over) max(a = 0, b = FULL_SCORE - misses * MISS_PENALTY) else 0

    LaunchedEffect(key1 = second) {
        val one = first ?: return@LaunchedEffect
        val other = second ?: return@LaunchedEffect
        if (deck[one] == deck[other]) {
            matched = matched + one + other
            first = null
            second = null
            if (matched.size == deck.size) {
                playing = false
                over = true
                currentOnScore(max(a = 0, b = FULL_SCORE - misses * MISS_PENALTY))
            }
        } else {
            misses++
            delay(timeMillis = 700L)
            first = null
            second = null
        }
    }

    LoopingTrack(musicPlayer = musicPlayer, key = "matching_pairs_music", track = AudioResource.Calm.path, playing = playing)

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
                modifier = Modifier.widthIn(max = 360.dp),
                verticalArrangement = Arrangement.spacedBy(space = 8.dp),
            ) {
                repeat(times = pairIcons.size * 2 / COLUMNS) { row ->
                    Row(horizontalArrangement = Arrangement.spacedBy(space = 8.dp)) {
                        repeat(times = COLUMNS) { column ->
                            val card = row * COLUMNS + column
                            val faceUp = card == first || card == second || card in matched
                            Card(
                                modifier = Modifier
                                    .testTag(tag = "matching_pairs_card_$card")
                                    .weight(weight = 1f)
                                    .aspectRatio(ratio = 1f)
                                    .clickable(enabled = playing && second == null && !faceUp) {
                                        val one = first
                                        if (one == null) {
                                            first = card
                                        } else {
                                            if (deck[one] == deck[card]) playPair()
                                            second = card
                                        }
                                    },
                                selected = card in matched,
                            ) {
                                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                    val icon = deck.getOrNull(index = card)?.let { pairIcons[it] }
                                    if (faceUp && icon != null) Icon(modifier = Modifier.size(size = 32.dp), imageVector = icon)
                                }
                            }
                        }
                    }
                }
            }
        }
        GameStart(
            hint = "game_matching_pairs_hint",
            over = over,
            playing = playing,
            onStart = {
                deck = (pairIcons.indices + pairIcons.indices).shuffled()
                matched = emptySet()
                first = null
                second = null
                misses = 0
                over = false
                playing = true
            },
            onStop = {
                playing = false
                deck = emptyList()
                matched = emptySet()
                first = null
                second = null
                misses = 0
                over = false
            },
        )
    }
}

@PreviewLightDark
@Composable
private fun MatchingPairsGamePreview() = Preview {
    MatchingPairsGame()
}
