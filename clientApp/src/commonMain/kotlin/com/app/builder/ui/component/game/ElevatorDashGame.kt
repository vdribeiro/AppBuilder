package com.app.builder.ui.component.game

import kotlin.math.max
import kotlin.random.Random
import kotlinx.coroutines.delay
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Elevator
import androidx.compose.material.icons.filled.Flag
import androidx.compose.material.icons.filled.Person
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
import com.app.builder.ui.LocalTypography
import com.app.builder.ui.Preview
import com.app.builder.ui.core.card.Card
import com.app.builder.ui.core.image.Icon
import com.app.builder.ui.core.text.Text

/** The number of floors of the building. */
private const val FLOORS = 5

/** The patience of the first passenger, in tenths of a second. */
private const val FIRST_PATIENCE = 80

/**
 * A passenger of the [ElevatorDashGame].
 *
 * @property from The floor the passenger waits on.
 * @property to The floor the passenger wants to reach.
 * @property aboard Whether the lift has picked the passenger up.
 */
private data class Passenger(val from: Int, val to: Int, val aboard: Boolean = false)

/**
 * Builds a passenger waiting on a floor the lift is not on, going to another floor.
 *
 * @param lift The floor the lift is on.
 * @return The passenger.
 */
private fun randomPassenger(lift: Int): Passenger {
    val from = (0 until FLOORS).filter { it != lift }.random(random = Random)
    return Passenger(from = from, to = (0 until FLOORS).filter { it != from }.random(random = Random))
}

/**
 * A game where clicking a floor sends the lift there, to pick a waiting passenger up and take them to the floor they want. Each passenger delivered scores a point and the next one is less patient, and the round ends when a passenger's patience runs out.
 *
 * @param modifier The [Modifier] to be applied to the root layout.
 * @param best The best score so far.
 * @param onScore Callback invoked with the score of a round when it ends.
 */
@Composable
fun ElevatorDashGame(
    modifier: Modifier = Modifier,
    best: Int = 0,
    onScore: (Int) -> Unit = {},
) {
    val typography = LocalTypography.current
    val currentOnScore by rememberUpdatedState(newValue = onScore)
    var lift by remember { mutableIntStateOf(value = 0) }
    var destination by remember { mutableIntStateOf(value = 0) }
    var passenger by remember { mutableStateOf<Passenger?>(value = null) }
    var patience by remember { mutableIntStateOf(value = FIRST_PATIENCE) }
    var score by remember { mutableIntStateOf(value = 0) }
    var playing by remember { mutableStateOf(value = false) }
    var over by remember { mutableStateOf(value = false) }

    LaunchedEffect(key1 = playing) {
        if (!playing) return@LaunchedEffect
        var ticks = 0
        while (true) {
            delay(timeMillis = 100L)
            ticks++
            patience--
            if (ticks % 2 == 0 && lift != destination) lift += if (destination > lift) 1 else -1
            val waiting = passenger
            when {
                waiting == null -> Unit
                !waiting.aboard && lift == waiting.from -> passenger = waiting.copy(aboard = true)
                waiting.aboard && lift == waiting.to -> {
                    score++
                    passenger = randomPassenger(lift = lift)
                    patience = max(a = 30, b = FIRST_PATIENCE - score * 4)
                }
            }
            if (patience <= 0) {
                passenger = null
                playing = false
                over = true
                currentOnScore(score)
                break
            }
        }
    }

    Column(
        modifier = modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(space = 16.dp),
    ) {
        GameStatus(score = score, best = max(a = best, b = if (over) score else 0), time = "${patience / 10}.${patience % 10}")
        Box(
            modifier = Modifier
                .weight(weight = 1f)
                .fillMaxWidth(),
            contentAlignment = Alignment.Center,
        ) {
            Column(
                modifier = Modifier.widthIn(max = 320.dp),
                verticalArrangement = Arrangement.spacedBy(space = 8.dp),
            ) {
                (FLOORS - 1 downTo 0).forEach { floor ->
                    val waiting = passenger
                    Card(
                        modifier = Modifier
                            .testTag(tag = "elevator_dash_floor_$floor")
                            .fillMaxWidth()
                            .height(height = 56.dp)
                            .clickable(enabled = playing) { destination = floor },
                        selected = playing && destination == floor,
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(horizontal = 16.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(space = 8.dp),
                        ) {
                            Text(text = floor.toString(), style = typography.titleMedium)
                            Spacer(modifier = Modifier.weight(weight = 1f))
                            if (waiting != null && !waiting.aboard && waiting.from == floor) {
                                Icon(imageVector = Icons.Default.Person)
                                Text(text = "→ ${waiting.to}", style = typography.titleMedium)
                            }
                            if (waiting != null && waiting.aboard && waiting.to == floor) Icon(imageVector = Icons.Default.Flag)
                            if (lift == floor) {
                                if (waiting?.aboard == true) Icon(imageVector = Icons.Default.Person)
                                Icon(imageVector = Icons.Default.Elevator)
                            }
                        }
                    }
                }
            }
        }
        GameStart(
            hint = "game_elevator_dash_hint",
            over = over,
            enabled = !playing,
            onStart = {
                score = 0
                lift = 0
                destination = 0
                patience = FIRST_PATIENCE
                passenger = randomPassenger(lift = 0)
                over = false
                playing = true
            },
        )
    }
}

@PreviewLightDark
@Composable
private fun ElevatorDashGamePreview() = Preview {
    ElevatorDashGame()
}
