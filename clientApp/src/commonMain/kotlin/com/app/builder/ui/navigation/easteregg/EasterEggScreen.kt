package com.app.builder.ui.navigation.easteregg

import kotlinx.collections.immutable.toImmutableList
import kotlinx.serialization.Serializable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.TouchApp
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.tooling.preview.PreviewLightDark
import com.app.builder.ui.Preview
import com.app.builder.ui.component.bar.TopActionBar
import com.app.builder.ui.component.game.EasterEggCell
import com.app.builder.ui.component.game.EasterEggs
import com.app.builder.ui.navigation.LocalRouter
import com.app.builder.ui.navigation.Screen
import com.app.builder.ui.screen.Screen

/**
 * The games of the Easter egg screen.
 *
 * @property translationKey The translation key of the game's name.
 * @property icon The game's icon.
 */
@Serializable
enum class MiniGame(val translationKey: String, val icon: ImageVector) {
    /** Drops sliding blocks on a tower. */
    STACKER(translationKey = "easter_egg_stacker", icon = Icons.Default.Layers),
    /** Counts the clicks of a round of ten seconds. */
    PUNCH_CLICKER(translationKey = "easter_egg_punch_clicker", icon = Icons.Default.TouchApp),
    /** Fixes the cells of a grid as they break. */
    WHACK_A_MOLE(translationKey = "easter_egg_whack_a_mole", icon = Icons.Default.Build)
}

/** The Easter Egg Screen, showing the games as a grid of square cells, each opening its game, and a button rolling the credits. */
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
        EasterEggs(
            games = MiniGame.entries.map { EasterEggCell(name = it.translationKey, icon = it.icon) }.toImmutableList(),
            onGameClick = { name ->
                MiniGame.entries.firstOrNull { it.translationKey == name }?.let { router.navigate(screen = Screen.EasterEggGame(game = it)) }
            },
            onCreditsClick = { router.navigate(screen = Screen.Credits) },
        )
    }
}

@PreviewLightDark
@Composable
private fun EasterEggScreenPreview() = Preview {
    EasterEggScreen()
}
