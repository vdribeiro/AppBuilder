package com.app.builder.ui.navigation.user

import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.ImmutableSet
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.persistentSetOf
import com.app.builder.domain.user.User
import com.app.builder.ui.feature.user.UserItem

/** Actions that can be dispatched to a user list store. */
sealed interface UserListScreenAction {
    /**
     * Selects a user, navigating to its detail screen.
     *
     * @param userUuid UUID of the user that was selected.
     */
    data class SelectUser(val userUuid: String): UserListScreenAction
    /**
     * Selects the account of a user, navigating to its account screen.
     *
     * @param userUuid UUID of the user whose account was selected.
     */
    data class SelectAccount(val userUuid: String): UserListScreenAction

    /** Requests a sync of the users and their accounts. */
    data object SyncUsers: UserListScreenAction
}

/**
 * State of the user list, holding the users to display.
 *
 * @property users Users currently displayed.
 * @property visibleProperties User properties shown on each row.
 * @property openUserUuid UUID of the user whose detail or account screen is open, or `null` when none is.
 * @property selectedUserUuid UUID of the user selected last, kept after its detail or account screen closes, or `null` when none was selected.
 */
data class UserListScreenState(
    val users: ImmutableList<UserItem> = persistentListOf(),
    val visibleProperties: ImmutableSet<User.Property> = persistentSetOf(),
    val openUserUuid: String? = null,
    val selectedUserUuid: String? = null,
)
