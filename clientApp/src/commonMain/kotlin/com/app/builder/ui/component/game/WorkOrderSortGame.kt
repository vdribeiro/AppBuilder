package com.app.builder.ui.component.game

import kotlin.math.max
import kotlin.random.Random
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bathtub
import androidx.compose.material.icons.filled.Carpenter
import androidx.compose.material.icons.filled.Chair
import androidx.compose.material.icons.filled.DoorFront
import androidx.compose.material.icons.filled.ElectricalServices
import androidx.compose.material.icons.filled.Lightbulb
import androidx.compose.material.icons.filled.Outlet
import androidx.compose.material.icons.filled.Plumbing
import androidx.compose.material.icons.filled.Power
import androidx.compose.material.icons.filled.Shower
import androidx.compose.material.icons.filled.TableRestaurant
import androidx.compose.material.icons.filled.WaterDrop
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.tooling.preview.PreviewLightDark
import androidx.compose.ui.unit.dp
import com.app.builder.data.resource.AudioResource
import com.app.builder.ui.Preview
import com.app.builder.ui.core.card.Card
import com.app.builder.ui.core.image.Icon
import com.app.builder.ui.core.progress.ProgressIndicator

/**
 * A work order of the [WorkOrderSortGame].
 *
 * @property icon The icon of what the order is about.
 * @property team The index of the team the order belongs to.
 */
private class WorkOrder(val icon: ImageVector, val team: Int)

/** The icon of each team: plumbing, electrical and carpentry. */
private val teamIcons = listOf(Icons.Default.Plumbing, Icons.Default.ElectricalServices, Icons.Default.Carpenter)

/** The orders that can arrive. */
private val workOrders = listOf(
    WorkOrder(icon = Icons.Default.WaterDrop, team = 0),
    WorkOrder(icon = Icons.Default.Shower, team = 0),
    WorkOrder(icon = Icons.Default.Bathtub, team = 0),
    WorkOrder(icon = Icons.Default.Lightbulb, team = 1),
    WorkOrder(icon = Icons.Default.Power, team = 1),
    WorkOrder(icon = Icons.Default.Outlet, team = 1),
    WorkOrder(icon = Icons.Default.Chair, team = 2),
    WorkOrder(icon = Icons.Default.DoorFront, team = 2),
    WorkOrder(icon = Icons.Default.TableRestaurant, team = 2),
)

/** The number of teams a round starts with. */
private const val FIRST_TEAMS = 2

/** The score from which every team takes orders. */
private const val ALL_TEAMS_SCORE = 8

/** The number of orders after which the teams change places. */
private const val SHUFFLE_EVERY = 5

/**
 * Counts the teams taking orders at a score.
 *
 * @param score The score of the round.
 * @return The number of teams.
 */
private fun teamsAt(score: Int): Int = if (score < ALL_TEAMS_SCORE) FIRST_TEAMS else teamIcons.size

/**
 * A game where work orders arrive one at a time and each has to be sent to its team before its time runs out. Each order sent scores a point and gives the next one less time, the teams change places every five orders and a third team joins at eight. The round ends on an order sent to the wrong team or left too long.
 *
 * @param modifier The [Modifier] to be applied to the root layout.
 * @param best The best score so far.
 * @param onScore Callback invoked with the score of a round when it ends.
 */
@Composable
fun WorkOrderSortGame(
    modifier: Modifier = Modifier,
    best: Int = 0,
    onScore: (Int) -> Unit = {},
) {
    val currentOnScore by rememberUpdatedState(newValue = onScore)
    val playSorted = rememberGameSound(key = "work_order_sort_sorted", sound = AudioResource.Click)
    var order by remember { mutableStateOf<WorkOrder?>(value = null) }
    var teams by remember { mutableStateOf(value = List(size = FIRST_TEAMS) { it }) }
    var time by remember { mutableFloatStateOf(value = 1f) }
    var score by remember { mutableIntStateOf(value = 0) }
    var playing by remember { mutableStateOf(value = false) }
    var over by remember { mutableStateOf(value = false) }

    LaunchedEffect(key1 = playing, key2 = score) {
        if (!playing) return@LaunchedEffect
        val limit = max(a = 900L, b = 2500L - 60L * score)
        var left = limit
        var last = withFrameMillis { it }
        time = 1f
        while (left > 0L) {
            val now = withFrameMillis { it }
            left -= now - last
            last = now
            time = max(a = 0f, b = left.toFloat() / limit)
        }
        playing = false
        over = true
        currentOnScore(score)
    }

    Column(
        modifier = modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(space = 16.dp),
    ) {
        GameStatus(score = score, best = max(a = best, b = if (over) score else 0))
        ProgressIndicator(modifier = Modifier.fillMaxWidth(), progress = time, circular = false)
        Box(
            modifier = Modifier
                .weight(weight = 1f)
                .fillMaxWidth(),
            contentAlignment = Alignment.Center,
        ) {
            Card(
                modifier = Modifier
                    .testTag(tag = "work_order_sort_order")
                    .size(size = 140.dp),
                selected = playing,
            ) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    if (playing) order?.let {
                        Icon(
                            modifier = Modifier
                                .testTag(tag = "work_order_sort_order_team_${it.team}")
                                .size(size = 72.dp),
                            imageVector = it.icon,
                        )
                    }
                }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(space = 8.dp)) {
            teams.forEach { team ->
                Card(
                    modifier = Modifier
                        .testTag(tag = "work_order_sort_team_$team")
                        .weight(weight = 1f)
                        .height(height = 88.dp)
                        .clickable(enabled = playing) {
                            if (order?.team == team) {
                                playSorted()
                                val sorted = score + 1
                                val count = teamsAt(score = sorted)
                                if (count != teams.size || sorted % SHUFFLE_EVERY == 0) teams = List(size = count) { it }.shuffled()
                                order = workOrders.filter { it.team < count }.random()
                                score = sorted
                            } else {
                                playing = false
                                over = true
                                onScore(score)
                            }
                        },
                ) {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Icon(modifier = Modifier.size(size = 40.dp), imageVector = teamIcons[team])
                    }
                }
            }
        }
        GameStart(
            hint = "game_work_order_sort_hint",
            over = over,
            enabled = !playing,
            onStart = {
                score = 0
                time = 1f
                teams = List(size = FIRST_TEAMS) { it }.shuffled(random = Random)
                order = workOrders.filter { it.team < FIRST_TEAMS }.random()
                over = false
                playing = true
            },
        )
    }
}

@PreviewLightDark
@Composable
private fun WorkOrderSortGamePreview() = Preview {
    WorkOrderSortGame()
}
