package com.app.builder.ui.feature.timepunch

import kotlinx.coroutines.flow.combine
import com.app.builder.domain.gateway.timepunch.TimePunchUseCases
import com.app.builder.domain.gateway.user.UserUseCases
import com.app.builder.domain.user.User
import com.app.builder.ui.component.link.LinkPickerStore
import com.app.builder.ui.feature.user.UserItem
import com.app.builder.ui.feature.user.userLinkPickerStore

/**
 * Creates the store of a user picker, picking from every user that is not deleted and has a time punch that is not deleted, with the user list filters.
 *
 * @param userUseCases Use cases used to observe every user.
 * @param timePunchUseCases Use cases used to observe every time punch.
 * @param single Whether at most one user is ticked.
 * @return The user picker store.
 */
internal fun timePunchUserLinkPickerStore(userUseCases: UserUseCases, timePunchUseCases: TimePunchUseCases, single: Boolean = false): LinkPickerStore<User, UserItem> =
    userLinkPickerStore(
        candidates = combine(flow = userUseCases.observeUsers(), flow2 = timePunchUseCases.observeTimePunches()) { users, timePunches ->
            val punched = timePunches.filter { it.deletedAt == null }.mapTo(destination = mutableSetOf()) { it.userUuid }
            users.filter { it.deletedAt == null && it.uuid in punched }
        },
        single = single
    )
