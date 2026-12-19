package com.app.builder.ui.navigation.registry

import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.ImmutableSet
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.persistentSetOf
import com.app.builder.domain.registry.Registry
import com.app.builder.ui.feature.registry.RegistryItem

/** Actions that can be dispatched to a registry list store. */
sealed interface RegistryListScreenAction {
    /**
     * Selects a registry, navigating to its detail screen.
     *
     * @param registryUuid Request UUID of the registry that was selected.
     */
    data class SelectRegistry(val registryUuid: String): RegistryListScreenAction

    /** Requests a registries sync. */
    data object SyncRegistries: RegistryListScreenAction
}

/**
 * State of the registry list.
 *
 * @property registries Registries currently displayed.
 * @property visibleProperties Registry properties shown on each row.
 * @property openRegistryUuid Request UUID of the registry whose detail screen is open, or `null` when none is.
 * @property selectedRegistryUuid UUID of the registry selected last, kept after its detail screen closes, or `null` when none was selected.
 */
data class RegistryListScreenState(
    val registries: ImmutableList<RegistryItem> = persistentListOf(),
    val visibleProperties: ImmutableSet<Registry.Property> = persistentSetOf(),
    val openRegistryUuid: String? = null,
    val selectedRegistryUuid: String? = null,
)
