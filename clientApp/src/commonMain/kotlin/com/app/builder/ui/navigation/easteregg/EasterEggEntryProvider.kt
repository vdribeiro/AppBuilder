package com.app.builder.ui.navigation.easteregg

import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation3.runtime.EntryProviderScope
import androidx.navigation3.runtime.NavKey
import com.app.builder.ui.navigation.Screen

/** The Easter egg routes. */
fun EntryProviderScope<NavKey>.easterEggProvider() {
    entry<Screen.EasterEgg> {
        EasterEggScreen(
            store = viewModel { EasterEggScreenStore() },
        )
    }
    entry<Screen.EasterEggGame> {
        EasterEggGameScreen(
            store = viewModel { EasterEggGameScreenStore(state = EasterEggGameScreenState(game = it.game)) },
        )
    }
    entry<Screen.Credits> { CreditsScreen() }
}
