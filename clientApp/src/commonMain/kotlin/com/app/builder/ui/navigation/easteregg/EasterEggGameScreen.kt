package com.app.builder.ui.navigation.easteregg

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.tooling.preview.PreviewLightDark
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.app.builder.data.resource.AudioResource
import com.app.builder.ui.LocalAudioPlayer
import com.app.builder.ui.Preview
import com.app.builder.ui.component.bar.TopActionBar
import com.app.builder.ui.component.game.ElevatorDashGame
import com.app.builder.ui.component.game.MatchingPairsGame
import com.app.builder.ui.component.game.MeterReadingGame
import com.app.builder.ui.component.game.OddOneOutGame
import com.app.builder.ui.component.game.OnTimePunchGame
import com.app.builder.ui.component.game.PunchClickerGame
import com.app.builder.ui.component.game.ReactionGame
import com.app.builder.ui.component.game.SequenceGame
import com.app.builder.ui.component.game.ShiftPlannerGame
import com.app.builder.ui.component.game.SlidingTilesGame
import com.app.builder.ui.component.game.StackerGame
import com.app.builder.ui.component.game.TagCatcherGame
import com.app.builder.ui.component.game.WireConnectGame
import com.app.builder.ui.component.game.load
import com.app.builder.ui.component.game.play
import com.app.builder.ui.component.game.WhackAMoleGame
import com.app.builder.ui.navigation.LocalRouter
import com.app.builder.ui.screen.Screen
import com.app.builder.ui.store.Store
import com.app.builder.ui.store.previewStore

/**
 * The Easter Egg Game Screen, showing one of the games under its name with its best score on this device, and playing a sound when a round ends, a different one if it beats the best score.
 *
 * @param store Provides the game and its best score and receives the score of each round.
 */
@Composable
fun EasterEggGameScreen(
    store: Store<EasterEggGameScreenState, EasterEggGameScreenAction>
) {
    val state by store.stateFlow.collectAsStateWithLifecycle()
    val router = LocalRouter.current
    val audioPlayer = LocalAudioPlayer.current
    val onScore: (Int) -> Unit = {
        audioPlayer.play(sound = if (it > state.best) AudioResource.NewBest else AudioResource.RoundOver)
        store.send(action = EasterEggGameScreenAction.SaveScore(score = it))
    }

    LaunchedEffect(key1 = audioPlayer) { audioPlayer.load(sounds = listOf(AudioResource.RoundOver, AudioResource.NewBest)) }

    Screen(
        onBackClick = { router.back() },
        topBar = {
            TopActionBar(
                title = state.game.translationKey,
                onBackClick = { router.back() }
            )
        },
    ) {
        when (state.game) {
            MiniGame.STACKER -> StackerGame(best = state.best, onScore = onScore)
            MiniGame.PUNCH_CLICKER -> PunchClickerGame(best = state.best, onScore = onScore)
            MiniGame.WHACK_A_MOLE -> WhackAMoleGame(best = state.best, onScore = onScore)
            MiniGame.SEQUENCE -> SequenceGame(best = state.best, onScore = onScore)
            MiniGame.ON_TIME_PUNCH -> OnTimePunchGame(best = state.best, onScore = onScore)
            MiniGame.MATCHING_PAIRS -> MatchingPairsGame(best = state.best, onScore = onScore)
            MiniGame.TAG_CATCHER -> TagCatcherGame(best = state.best, onScore = onScore)
            MiniGame.SLIDING_TILES -> SlidingTilesGame(best = state.best, onScore = onScore)
            MiniGame.REACTION -> ReactionGame(best = state.best, onScore = onScore)
            MiniGame.ODD_ONE_OUT -> OddOneOutGame(best = state.best, onScore = onScore)
            MiniGame.WIRE_CONNECT -> WireConnectGame(best = state.best, onScore = onScore)
            MiniGame.SHIFT_PLANNER -> ShiftPlannerGame(best = state.best, onScore = onScore)
            MiniGame.METER_READING -> MeterReadingGame(best = state.best, onScore = onScore)
            MiniGame.ELEVATOR_DASH -> ElevatorDashGame(best = state.best, onScore = onScore)
        }
    }
}

@PreviewLightDark
@Composable
private fun EasterEggGameScreenPreview() = Preview {
    EasterEggGameScreen(
        store = previewStore(initialState = EasterEggGameScreenState(game = MiniGame.STACKER)),
    )
}
