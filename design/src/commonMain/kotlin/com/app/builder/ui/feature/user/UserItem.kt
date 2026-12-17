package com.app.builder.ui.feature.user

import androidx.compose.runtime.Immutable
import com.app.builder.domain.user.User
import com.app.builder.ui.core.image.Image

/**
 * A user as shown by [UserList] and [UserCard].
 *
 * @property user The user.
 * @property account Whether the account of the user is active, or `null` when the user has no account.
 * @property avatar The avatar image of the user, or `null` when the user has none.
 */
@Immutable
data class UserItem(
    val user: User,
    val account: Boolean? = null,
    val avatar: Image? = null,
)
