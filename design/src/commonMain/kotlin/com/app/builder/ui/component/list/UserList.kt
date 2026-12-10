package com.app.builder.ui.component.list

import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.KeyOff
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.tooling.preview.PreviewLightDark
import com.app.builder.core.security.uuid
import com.app.builder.ui.InjectTranslations
import com.app.builder.ui.Preview
import com.app.builder.ui.component.image.Avatar
import com.app.builder.ui.core.image.Icon
import com.app.builder.ui.core.image.Image
import com.app.builder.ui.core.list.LazyColumn
import com.app.builder.ui.getDateTime
import com.app.builder.ui.getTranslation

/**
 * User list.
 *
 * @param modifier The [Modifier] to be applied to the root layout.
 * @param items An [ImmutableList] of [UserItem]s.
 * @param scrollToUuid UUID of the item the list scrolls to when it is not fully visible, or `null` for none.
 * @param onClick A callback invoked when an item is selected by the user.
 */
@Composable
fun UserList(
    modifier: Modifier = Modifier,
    items: ImmutableList<UserItem> = persistentListOf(),
    scrollToUuid: String? = null,
    onClick: (UserItem) -> Unit = {}
) {
    val state = rememberLazyListState()
    ScrollToItem(state = state, items = items, key = scrollToUuid) { it.uuid }

    LazyColumn(
        modifier = modifier
            .testTag(tag = "user_list")
            .fillMaxSize(),
        state = state,
        horizontalAlignment = Alignment.Start,
    ) {
        itemsIndexed(items = items, key = { _, item -> item.uuid }) { index, item ->
            EntityRow(
                modifier = Modifier
                    .testTag(tag = "user_row_$index")
                    .clickable { onClick(item) },
                selected = item.selected,
                deleted = item.deleted,
                checked = item.checked,
                headline = item.name,
                metadata = listOf(
                    item.uuid.takeIf { item.uuidVisible },
                    item.modifiedAt?.let { getDateTime(utc = it) },
                    item.deletedAt?.let { getDateTime(utc = it) },
                ),
                leadingContent = { Avatar(name = item.name, image = item.avatar, contentDescription = item.name) },
                trailingContent = item.account?.let { active ->
                    {
                        Icon(
                            modifier = Modifier.testTag(tag = "user_account_$index"),
                            imageVector = if (active) Icons.Filled.Key else Icons.Filled.KeyOff,
                            contentDescription = getTranslation(key = if (active) "user_account" else "user_account_inactive")
                        )
                    }
                }
            )
        }
    }
}

/**
 * User item.
 *
 * @property uuid A unique identifier of the user. Defaults to a random UUID.
 * @property selected Whether the user is the one currently open.
 * @property deleted Whether the user is deleted.
 * @property checked Whether the user is ticked in a picker, or `null` outside a picker.
 * @property uuidVisible Whether the UUID is shown on the row.
 * @property modifiedAt The timestamp indicating when this user was last updated, as a UTC ISO-8601 string shown as a localized date-time.
 * @property deletedAt The timestamp indicating when this user was last deleted, as a UTC ISO-8601 string shown as a localized date-time.
 * @property name The name of the user. Defaults to `null`.
 * @property account Whether the account of the user is active, shown as a key at the end of the row, or `null` to show none, as when the user has no account.
 * @property avatar The avatar image of the user. Defaults to `null`.
 */
@Stable
data class UserItem(
    val uuid: String = uuid().toString(),
    val selected: Boolean = false,
    val deleted: Boolean = false,
    val checked: Boolean? = null,
    val uuidVisible: Boolean = false,
    val modifiedAt: String? = null,
    val deletedAt: String? = null,
    val name: String? = null,
    val account: Boolean? = null,
    val avatar: Image? = null
)

@PreviewLightDark
@Composable
private fun UserListPreview() = Preview {
    InjectTranslations(
        translations = mapOf(
            "user_account" to "Account",
            "user_account_inactive" to "Account inactive",
        )
    )
    UserList(
        items = persistentListOf(
            UserItem(
                name = "Vitor Ribeiro",
                account = true
            ),
            UserItem(
                name = "Jane Doe",
                selected = true,
                account = false
            ),
            UserItem(
                name = "John Roe"
            )
        )
    )
}
