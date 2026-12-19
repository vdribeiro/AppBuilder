package com.app.builder.ui.feature.user

import kotlin.time.Instant
import kotlin.uuid.Uuid
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.ImmutableSet
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.persistentSetOf
import kotlinx.collections.immutable.toImmutableSet
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.KeyOff
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.tooling.preview.PreviewLightDark
import com.app.builder.domain.user.User
import com.app.builder.domain.user.User.Property
import com.app.builder.ui.InjectTranslations
import com.app.builder.ui.Preview
import com.app.builder.ui.component.image.Avatar
import com.app.builder.ui.component.list.EntityRow
import com.app.builder.ui.component.list.ScrollToItem
import com.app.builder.ui.core.button.Button
import com.app.builder.ui.core.button.ButtonStyle
import com.app.builder.ui.core.image.Icon
import com.app.builder.ui.core.list.LazyColumn
import com.app.builder.ui.getDateTime
import com.app.builder.ui.getTranslation

/**
 * User list, showing on each row only the properties in [visibleProperties].
 *
 * @param modifier The [Modifier] to be applied to the root layout.
 * @param items An [ImmutableList] of [UserItem]s.
 * @param visibleProperties The user properties shown on each row.
 * @param selectedUuid UUID of the user that is currently open, shown as selected, or `null` for none.
 * @param checkedUuids UUIDs of the users ticked in a picker, or `null` outside a picker, where rows have no checkbox.
 * @param scrollToUuid UUID of the item the list scrolls to when it is not fully visible, or `null` for none.
 * @param onAccountClick A callback invoked when the account button of an item is clicked, or `null` to show the account as an icon.
 * @param onClick A callback invoked when an item is selected by the user.
 */
@Composable
fun UserList(
    modifier: Modifier = Modifier,
    items: ImmutableList<UserItem> = persistentListOf(),
    visibleProperties: ImmutableSet<Property> = Property.entries.toImmutableSet(),
    selectedUuid: String? = null,
    checkedUuids: ImmutableSet<Uuid>? = null,
    scrollToUuid: String? = null,
    onAccountClick: ((UserItem) -> Unit)? = null,
    onClick: (UserItem) -> Unit = {}
) {
    val state = rememberLazyListState()
    ScrollToItem(state = state, items = items, key = scrollToUuid) { it.user.uuid.toString() }

    LazyColumn(
        modifier = modifier
            .testTag(tag = "user_list")
            .fillMaxSize(),
        state = state,
        horizontalAlignment = Alignment.Start,
    ) {
        itemsIndexed(items = items, key = { _, item -> item.user.uuid.toString() }) { index, item ->
            val user = item.user
            val uuid = user.uuid.toString()
            val name = user.name.takeIf { Property.NAME in visibleProperties }
            EntityRow(
                modifier = Modifier
                    .testTag(tag = "user_row_$index")
                    .clickable { onClick(item) },
                selected = uuid == selectedUuid,
                deleted = user.deletedAt != null,
                checked = checkedUuids?.contains(element = user.uuid),
                headline = name,
                metadata = listOf(
                    uuid.takeIf { Property.UUID in visibleProperties },
                    user.createdAt.takeIf { Property.CREATED_AT in visibleProperties }?.let { getDateTime(utc = it.toString()) },
                    user.modifiedAt.takeIf { Property.MODIFIED_AT in visibleProperties }?.let { getDateTime(utc = it.toString()) },
                    user.deletedAt?.takeIf { Property.DELETED_AT in visibleProperties }?.let { getDateTime(utc = it.toString()) },
                ),
                leadingContent = if (Property.AVATAR in visibleProperties) {
                    { Avatar(name = user.name, image = item.avatar, contentDescription = user.name) }
                } else null,
                trailingContent = item.account?.takeIf { Property.ACCOUNT in visibleProperties }?.let { active ->
                    {
                        val icon = @Composable { modifier: Modifier ->
                            Icon(
                                modifier = modifier,
                                imageVector = if (active) Icons.Filled.Key else Icons.Filled.KeyOff,
                                contentDescription = getTranslation(key = if (active) "user_account" else "user_account_inactive")
                            )
                        }
                        if (onAccountClick == null) icon(Modifier.testTag(tag = "user_account_$index")) else Button(
                            modifier = Modifier.testTag(tag = "user_account_$index"),
                            style = ButtonStyle.TEXT,
                            content = { icon(Modifier) },
                            onClick = { onAccountClick(item) }
                        )
                    }
                }
            )
        }
    }
}

@PreviewLightDark
@Composable
private fun UserListPreview() = Preview {
    InjectTranslations(
        translations = mapOf(
            "user_account" to "Account",
            "user_account_inactive" to "Account inactive",
        )
    )
    val selected = User(name = "Jane Doe")
    UserList(
        items = persistentListOf(
            UserItem(user = User(name = "Vitor Ribeiro"), account = true),
            UserItem(user = selected, account = false),
            UserItem(user = User(name = "John Roe")),
            UserItem(user = User(name = "Gone", deletedAt = Instant.parse(input = "2026-11-09T10:00:00Z")))
        ),
        visibleProperties = persistentSetOf(Property.NAME, Property.AVATAR, Property.ACCOUNT),
        selectedUuid = selected.uuid.toString(),
        onAccountClick = {}
    )
}

@PreviewLightDark
@Composable
private fun UserListPickerPreview() = Preview {
    val checked = User(name = "Vitor Ribeiro")
    UserList(
        items = persistentListOf(
            UserItem(user = checked),
            UserItem(user = User(name = "Jane Doe"))
        ),
        visibleProperties = persistentSetOf(Property.NAME, Property.AVATAR),
        checkedUuids = persistentSetOf(checked.uuid)
    )
}
