package com.app.builder.ui.navigation.easteregg

import kotlinx.collections.immutable.toImmutableList
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Movie
import androidx.compose.runtime.Composable
import androidx.compose.ui.tooling.preview.PreviewLightDark
import com.app.builder.ui.Preview
import com.app.builder.ui.component.bar.TopActionBar
import com.app.builder.ui.component.container.IconGrid
import com.app.builder.ui.component.container.IconGridCell
import com.app.builder.ui.navigation.LocalRouter
import com.app.builder.ui.navigation.Screen
import com.app.builder.ui.screen.Screen

/** The Easter Egg Screen, showing a grid of square cells: the first rolls the credits and the others open their game. */
@Composable
fun EasterEggScreen() {
    val router = LocalRouter.current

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
                MiniGame.entries.forEach { add(element = IconGridCell(name = it.translationKey, icon = it.icon)) }
            }.toImmutableList(),
            onCellClick = { name ->
                if (name == CREDITS) router.navigate(screen = Screen.Credits)
                else MiniGame.entries.firstOrNull { it.translationKey == name }?.let { router.navigate(screen = Screen.EasterEggGame(game = it)) }
            },
        )
    }
}

/** The translation key of the credits cell's name. */
private const val CREDITS = "easter_egg_credits"

@PreviewLightDark
@Composable
private fun EasterEggScreenPreview() = Preview {
    EasterEggScreen()
}
