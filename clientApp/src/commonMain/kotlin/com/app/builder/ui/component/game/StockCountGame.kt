package com.app.builder.ui.component.game

import kotlin.math.max
import kotlin.math.min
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Lightbulb
import androidx.compose.material.icons.filled.Settings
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

/** The icon of each kind of part. */
private val partIcons = listOf(Icons.Default.Build, Icons.Default.Settings, Icons.Default.Lightbulb)

/** The number of places on each row of the shelf. */
private const val COLUMNS = 6

/** The number of rows of the shelf. */
private const val ROWS = 5

/** The number of parts on the first shelf, each shelf after it having two more up to [MOST_PARTS]. */
private const val FIRST_PARTS = 6

/** The most parts a shelf has. */
private const val MOST_PARTS = COLUMNS * ROWS - 4

/**
 * A shelf of the [StockCountGame] and the question asked about it.
 *
 * @property places The kind of part on each place of the shelf, `null` for an empty place.
 * @property asked The kind of part to count.
 * @property count The number of parts of the kind asked.
 * @property answers The answers offered, one of them being [count].
 */
private class Shelf(val places: List<Int?>, val asked: Int, val count: Int, val answers: List<Int>)

/**
 * Fills a shelf with random parts on random places and picks the kind to count and the answers to offer.
 *
 * @param parts The number of parts on the shelf.
 * @return The [Shelf].
 */
private fun randomShelf(parts: Int): Shelf {
    val places = (List(size = parts) { Random.nextInt(until = partIcons.size) } + List(size = COLUMNS * ROWS - parts) { null }).shuffled()
    val asked = Random.nextInt(until = partIcons.size)
    val count = places.count { it == asked }
    val wrong = generateSequence { count + Random.nextInt(from = -3, until = 4) }.filter { it >= 0 && it != count }.distinct().take(n = 3)
    return Shelf(places = places, asked = asked, count = count, answers = (wrong + count).toList().shuffled())
}

/**
 * A game where a shelf shows a pile of mixed parts for a moment and then asks how many parts of one kind it had, offering four answers. Each right answer sounds, scores a point and puts more parts on the next shelf, and the round ends on the first wrong answer.
 *
 * @param modifier The [Modifier] to be applied to the root layout.
 * @param best The best score so far.
 * @param onScore Callback invoked with the score of a round when it ends.
 */
@Composable
fun StockCountGame(
    modifier: Modifier = Modifier,
    best: Int = 0,
    onScore: (Int) -> Unit = {},
) {
    val musicPlayer = LocalMusicPlayer.current
    val typography = LocalTypography.current
    val soundEffects = LocalSoundEffects.current
    val playCorrect = rememberSound(soundEffects = soundEffects, sound = AudioResource.Catch.path)
    var shelf by remember { mutableStateOf<Shelf?>(value = null) }
    var showing by remember { mutableStateOf(value = false) }
    var score by remember { mutableIntStateOf(value = 0) }
    var playing by remember { mutableStateOf(value = false) }
    var over by remember { mutableStateOf(value = false) }

    LaunchedEffect(key1 = playing, key2 = shelf) {
        val shown = shelf ?: return@LaunchedEffect
        if (!playing) return@LaunchedEffect
        showing = true
        delay(timeMillis = 1200L + 120L * shown.places.count { it != null })
        showing = false
    }

    LoopingTrack(musicPlayer = musicPlayer, key = "stock_count_music", track = AudioResource.Shelves.path, playing = playing)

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
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(space = 8.dp),
            ) {
                Card(
                    modifier = Modifier
                        .testTag(tag = "stock_count_shelf")
                        .fillMaxWidth(),
                    selected = showing,
                ) {
                    Column(modifier = Modifier.padding(all = 8.dp)) {
                        repeat(times = ROWS) { row ->
                            Row {
                                repeat(times = COLUMNS) { column ->
                                    Box(
                                        modifier = Modifier
                                            .weight(weight = 1f)
                                            .aspectRatio(ratio = 1f),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        val part = shelf?.places?.get(index = row * COLUMNS + column)
                                        if (showing && part != null) Icon(modifier = Modifier.testTag(tag = "stock_count_part_$part"), imageVector = partIcons[part])
                                    }
                                }
                            }
                        }
                    }
                }
                Row(
                    modifier = Modifier.height(height = 40.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    val asked = shelf?.asked
                    if (playing && !showing && asked != null) {
                        Icon(
                            modifier = Modifier
                                .testTag(tag = "stock_count_asked_$asked")
                                .size(size = 32.dp),
                            imageVector = partIcons[asked],
                        )
                        Text(text = " ?", style = typography.headlineMedium)
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(space = 8.dp)) {
                    (shelf?.answers ?: List(size = 4) { null }).forEach { answer ->
                        Card(
                            modifier = Modifier
                                .testTag(tag = "stock_count_answer_$answer")
                                .weight(weight = 1f)
                                .height(height = 64.dp)
                                .clickable(enabled = playing && !showing && answer != null) {
                                    if (answer == shelf?.count) {
                                        playCorrect()
                                        score++
                                        showing = true
                                        shelf = randomShelf(parts = min(a = MOST_PARTS, b = FIRST_PARTS + 2 * score))
                                    } else {
                                        playing = false
                                        over = true
                                        onScore(score)
                                    }
                                },
                        ) {
                            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                if (playing && !showing && answer != null) Text(text = answer.toString(), style = typography.titleLarge)
                            }
                        }
                    }
                }
            }
        }
        GameStart(
            hint = "game_stock_count_hint",
            over = over,
            playing = playing,
            onStart = {
                score = 0
                showing = true
                shelf = randomShelf(parts = FIRST_PARTS)
                over = false
                playing = true
            },
            onStop = {
                playing = false
                shelf = null
                showing = false
                score = 0
                over = false
            },
        )
    }
}

@PreviewLightDark
@Composable
private fun StockCountGamePreview() = Preview {
    StockCountGame()
}
