package com.app.builder.ui.navigation.account

import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import com.app.builder.ui.component.list.AccountItem

/** Actions that can be dispatched to an account list store. */
sealed interface AccountListScreenAction {
    /**
     * Selects an account, navigating to its detail screen.
     *
     * @param userUuid UUID of the user whose account was selected.
     */
    data class SelectAccount(val userUuid: String): AccountListScreenAction
}

/**
 * State of the account list, holding the accounts to display.
 *
 * @property accounts Accounts currently displayed.
 * @property selectedUserUuid User UUID of the account selected last, kept after its detail screen closes, or `null` when none was selected.
 */
data class AccountListScreenState(
    val accounts: ImmutableList<AccountItem> = persistentListOf(),
    val selectedUserUuid: String? = null,
)
