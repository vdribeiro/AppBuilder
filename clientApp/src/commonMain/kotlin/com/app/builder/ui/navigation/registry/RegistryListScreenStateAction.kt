package com.app.builder.ui.navigation.registry

import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import com.app.builder.ui.component.list.RegistryItem

/** Actions that can be dispatched to a registry list store. */
sealed interface RegistryListScreenAction {
    /**
     * Selects a registry, navigating to its detail screen.
     *
     * @param registryUuid Request UUID of the registry that was selected.
     */
    data class SelectRegistry(val registryUuid: String): RegistryListScreenAction
}

/**
 * State of the registry list.
 *
 * @property registries Registries currently displayed.
 * @property selectedRegistryUuid UUID of the registry selected last, kept after its detail screen closes, or `null` when none was selected.
 */
data class RegistryListScreenState(
    val registries: ImmutableList<RegistryItem> = persistentListOf(),
    val selectedRegistryUuid: String? = null,
)
