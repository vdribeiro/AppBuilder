package com.app.builder.ui.feature.registry

import kotlinx.coroutines.flow.combine
import com.app.builder.domain.gateway.registry.RegistryUseCases
import com.app.builder.domain.gateway.user.UserUseCases
import com.app.builder.domain.user.User
import com.app.builder.ui.component.link.LinkPickerStore
import com.app.builder.ui.feature.user.UserItem
import com.app.builder.ui.feature.user.userLinkPickerStore

/**
 * Creates the store of a user picker, picking from every user that is not deleted and is the user of a registry, with the user list filters.
 *
 * @param userUseCases Use cases used to observe every user.
 * @param registryUseCases Use cases used to observe every registry.
 * @param single Whether at most one user is ticked.
 * @return The user picker store.
 */
internal fun registryUserLinkPickerStore(userUseCases: UserUseCases, registryUseCases: RegistryUseCases, single: Boolean = false): LinkPickerStore<User, UserItem> =
    userLinkPickerStore(
        candidates = combine(flow = userUseCases.observeUsers(), flow2 = registryUseCases.observeRegistries()) { users, entries ->
            val registered = entries.mapTo(destination = mutableSetOf()) { it.registry.userUuid }
            users.filter { it.deletedAt == null && it.uuid in registered }
        },
        single = single
    )
