package com.app.builder.ui.navigation.easteregg

import kotlinx.collections.immutable.ImmutableMap
import kotlinx.collections.immutable.persistentMapOf

/**
 * State for the easter egg screen.
 *
 * @property best The best score of each game played on this device.
 */
data class EasterEggScreenState(
    val best: ImmutableMap<MiniGame, Int> = persistentMapOf(),
)

/** The translation key of the credits cell's name. */
internal const val CREDITS = "easter_egg_credits"
