package com.app.builder.ui.feature.account

import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import androidx.compose.runtime.Immutable
import com.app.builder.domain.account.Account

/**
 * An account as shown by [AccountCard].
 *
 * @property account The account.
 * @property permissions The permissions of the account, one per entity that can be permitted.
 */
@Immutable
data class AccountItem(
    val account: Account,
    val permissions: ImmutableList<PermissionItem> = persistentListOf(),
)
