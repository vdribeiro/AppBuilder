package com.app.builder.ui.navigation.easteregg

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.tooling.preview.PreviewLightDark
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.app.builder.core.media.MusicPlayer
import com.app.builder.core.media.SoundEffects
import com.app.builder.data.resource.AudioResource
import com.app.builder.ui.LocalMusicPlayer
import com.app.builder.ui.LocalSoundEffects
import com.app.builder.ui.Preview
import com.app.builder.ui.component.bar.TopActionBar
import com.app.builder.ui.component.game.FuseBoxGame
import com.app.builder.ui.component.game.MatchingPairsGame
import com.app.builder.ui.component.game.MeterReadingGame
import com.app.builder.ui.component.game.OddOneOutGame
import com.app.builder.ui.component.game.OnTimePunchGame
import com.app.builder.ui.component.game.PunchClickerGame
import com.app.builder.ui.component.game.ReactionGame
import com.app.builder.ui.component.game.RoutePlannerGame
import com.app.builder.ui.component.game.SequenceGame
import com.app.builder.ui.component.game.SlidingTilesGame
import com.app.builder.ui.component.game.StackerGame
import com.app.builder.ui.component.game.StockCountGame
import com.app.builder.ui.component.game.TagCatcherGame
import com.app.builder.ui.component.game.WhackAMoleGame
import com.app.builder.ui.component.game.WireConnectGame
import com.app.builder.ui.core.button.Button
import com.app.builder.ui.core.image.Icon
import com.app.builder.ui.getTranslation
import com.app.builder.ui.media.rememberSound
import com.app.builder.ui.navigation.LocalRouter
import com.app.builder.ui.screen.Screen
import com.app.builder.ui.store.Store
import com.app.builder.ui.store.previewStore

/**
 * The Easter Egg Game Screen, showing one of the games under its name with its best score on this device, and playing a sound when a round ends, a different one if it beats the best score. A button on the top bar mutes the sound of the game, by giving the game a music player and sound effects that play nothing.
 *
 * @param store Provides the game and its best score and receives the score of each round.
 */
@Composable
fun EasterEggGameScreen(
    store: Store<EasterEggGameScreenState, EasterEggGameScreenAction>
) {
    val state by store.stateFlow.collectAsStateWithLifecycle()
    val router = LocalRouter.current
    val musicPlayer = if (state.muted) remember { MusicPlayer() } else LocalMusicPlayer.current
    val soundEffects = if (state.muted) remember { SoundEffects() } else LocalSoundEffects.current
    val playRoundOver = rememberSound(soundEffects = soundEffects, sound = AudioResource.RoundOver.path)
    val playNewBest = rememberSound(soundEffects = soundEffects, sound = AudioResource.NewBest.path)
    val onScore: (Int) -> Unit = {
        if (it > state.best) playNewBest() else playRoundOver()
        store.send(action = EasterEggGameScreenAction.SaveScore(score = it))
    }

    Screen(
        onBackClick = { router.back() },
        topBar = {
            TopActionBar(
                title = state.game.translationKey,
                onBackClick = { router.back() },
                actions = {
                    Button(
                        modifier = Modifier.testTag(tag = "game_mute"),
                        onClick = { store.send(action = EasterEggGameScreenAction.ToggleMute) },
                        content = {
                            Icon(
                                imageVector = if (state.muted) Icons.AutoMirrored.Filled.VolumeOff else Icons.AutoMirrored.Filled.VolumeUp,
                                contentDescription = getTranslation(key = if (state.muted) "game_unmute" else "game_mute"),
                            )
                        },
                    )
                },
            )
        },
    ) {
        CompositionLocalProvider(LocalMusicPlayer provides musicPlayer, LocalSoundEffects provides soundEffects) {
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
                MiniGame.METER_READING -> MeterReadingGame(best = state.best, onScore = onScore)
                MiniGame.ROUTE_PLANNER -> RoutePlannerGame(best = state.best, onScore = onScore)
                MiniGame.FUSE_BOX -> FuseBoxGame(best = state.best, onScore = onScore)
                MiniGame.STOCK_COUNT -> StockCountGame(best = state.best, onScore = onScore)
            }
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
