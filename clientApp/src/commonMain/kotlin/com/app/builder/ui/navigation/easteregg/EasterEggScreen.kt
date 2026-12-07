package com.app.builder.ui.navigation.easteregg

import kotlinx.collections.immutable.toImmutableList
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Movie
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.tooling.preview.PreviewLightDark
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.app.builder.ui.Preview
import com.app.builder.ui.component.bar.TopActionBar
import com.app.builder.ui.component.container.IconGrid
import com.app.builder.ui.component.container.IconGridCell
import com.app.builder.ui.getTranslation
import com.app.builder.ui.navigation.LocalRouter
import com.app.builder.ui.navigation.Screen
import com.app.builder.ui.screen.Screen
import com.app.builder.ui.store.Store
import com.app.builder.ui.store.previewStore

/**
 * The Easter Egg Screen, showing a grid of square cells: the first rolls the credits and the others open their game, each showing the game's best score once it has one.
 *
 * @param store Provides the best score of each game.
 */
@Composable
fun EasterEggScreen(
    store: Store<EasterEggScreenState, Unit>
) {
    val state by store.stateFlow.collectAsStateWithLifecycle()
    val router = LocalRouter.current
    val bestLabel = getTranslation(key = "game_best")

    Screen(
        onBackClick = { router.back() },
        topBar = {
            TopActionBar(
                title = "easter_egg_title",
                onBackClick = { router.back() }
            )
        },
    ) {
        IconGrid(
            cells = buildList {
                add(element = IconGridCell(name = CREDITS, icon = Icons.Default.Movie))
                MiniGame.entries.forEach { game -> add(element = IconGridCell(name = game.translationKey, icon = game.icon, detail = state.best[game]?.let { "$bestLabel: $it" })) }
            }.toImmutableList(),
            onCellClick = { name ->
                if (name == CREDITS) router.navigate(screen = Screen.Credits)
                else MiniGame.entries.firstOrNull { it.translationKey == name }?.let { router.navigate(screen = Screen.EasterEggGame(game = it)) }
            },
        )
    }
}

@PreviewLightDark
@Composable
private fun EasterEggScreenPreview() = Preview {
    EasterEggScreen(
        store = previewStore(initialState = EasterEggScreenState()),
    )
}
