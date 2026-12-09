package com.app.builder.ui.component.list

import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.tooling.preview.PreviewLightDark
import com.app.builder.core.security.uuid
import com.app.builder.ui.Preview
import com.app.builder.ui.core.list.LazyColumn
import com.app.builder.ui.getDateTime

/**
 * Account list.
 *
 * @param modifier The [Modifier] to be applied to the root layout.
 * @param items An [ImmutableList] of [AccountItem]s.
 * @param scrollToUuid User UUID of the item the list scrolls to when it is not fully visible, or `null` for none.
 * @param onClick A callback invoked when an item is selected by the user.
 */
@Composable
fun AccountList(
    modifier: Modifier = Modifier,
    items: ImmutableList<AccountItem> = persistentListOf(),
    scrollToUuid: String? = null,
    onClick: (AccountItem) -> Unit = {}
) {
    val state = rememberLazyListState()
    ScrollToItem(state = state, items = items, key = scrollToUuid) { it.userUuid }

    LazyColumn(
        modifier = modifier
            .testTag(tag = "account_list")
            .fillMaxSize(),
        state = state,
        horizontalAlignment = Alignment.Start,
    ) {
        itemsIndexed(items = items, key = { _, item -> item.userUuid }) { index, item ->
            EntityRow(
                modifier = Modifier
                    .testTag(tag = "account_row_$index")
                    .clickable { onClick(item) },
                selected = item.selected,
                deleted = item.deleted,
                headline = item.username,
                metadata = listOf(
                    item.userUuid.takeIf { item.userUuidVisible },
                    item.modifiedAt?.let { getDateTime(utc = it) },
                    item.deletedAt?.let { getDateTime(utc = it) },
                )
            )
        }
    }
}

/**
 * Account item.
 *
 * @property userUuid A unique identifier of the user the account belongs to. Defaults to a random UUID.
 * @property selected Whether the account is the one currently open.
 * @property deleted Whether the account is disabled.
 * @property userUuidVisible Whether the user UUID is shown on the row.
 * @property modifiedAt The timestamp indicating when this account was last updated, as a UTC ISO-8601 string shown as a localized date-time.
 * @property deletedAt The timestamp indicating when this account was disabled, as a UTC ISO-8601 string shown as a localized date-time.
 * @property username The login username of the account. Defaults to `null`.
 */
@Stable
data class AccountItem(
    val userUuid: String = uuid().toString(),
    val selected: Boolean = false,
    val deleted: Boolean = false,
    val userUuidVisible: Boolean = false,
    val modifiedAt: String? = null,
    val deletedAt: String? = null,
    val username: String? = null
)

@PreviewLightDark
@Composable
private fun AccountListPreview() = Preview {
    AccountList(
        items = persistentListOf(
            AccountItem(
                username = "vitor.ribeiro"
            ),
            AccountItem(
                username = "jane.doe",
                selected = true
            )
        )
    )
}
