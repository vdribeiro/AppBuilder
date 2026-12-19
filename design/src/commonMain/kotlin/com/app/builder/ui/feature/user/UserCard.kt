package com.app.builder.ui.feature.user

import kotlin.time.Instant
import kotlinx.collections.immutable.persistentListOf
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.PreviewLightDark
import androidx.compose.ui.unit.dp
import com.app.builder.domain.user.User
import com.app.builder.ui.InjectTranslations
import com.app.builder.ui.Preview
import com.app.builder.ui.component.field.LinkItem
import com.app.builder.ui.component.field.LinkSection
import com.app.builder.ui.component.field.MetadataSection
import com.app.builder.ui.component.field.TextField
import com.app.builder.ui.component.image.Avatar
import com.app.builder.ui.core.card.Card
import com.app.builder.ui.getDateTime

/**
 * A user card, with the user's avatar and name on top, followed by [links], showing every property of the user, or none while [item] is `null`.
 *
 * @param modifier The [Modifier] to be applied to the root layout.
 * @param item The user to show, or `null` while it's still loading.
 * @param enabled Whether the user's properties can be edited.
 * @param onNameChange Callback for when the name changes.
 * @param links A slot rendered below the name, typically a [LinkSection].
 */
@Composable
fun UserCard(
    modifier: Modifier = Modifier,
    item: UserItem? = null,
    enabled: Boolean = false,
    onNameChange: (String) -> Unit = {},
    links: @Composable () -> Unit = {},
) {
    val user = item?.user

    Card(
        modifier = modifier
            .fillMaxWidth()
            .padding(all = 8.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 8.dp),
        ) {
            Row(
                modifier = Modifier.padding(start = 16.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Avatar(name = user?.name, image = item?.avatar, contentDescription = user?.name, size = 56.dp)
                if (user != null) {
                    TextField(
                        modifier = Modifier.weight(weight = 1f),
                        label = "user_name",
                        value = user.name,
                        editing = enabled,
                        onValueChange = onNameChange
                    )
                }
            }
            links()
            MetadataSection(
                entries = persistentListOf(
                    "user_uuid" to user?.uuid?.toString(),
                    "user_created_at" to user?.createdAt?.let { getDateTime(utc = it.toString()) },
                    "user_modified_at" to user?.modifiedAt?.let { getDateTime(utc = it.toString()) },
                    "user_deleted_at" to user?.deletedAt?.let { getDateTime(utc = it.toString()) },
                )
            )
        }
    }
}

@PreviewLightDark
@Composable
private fun UserCardPreview() = Preview {
    InjectTranslations(
        translations = mapOf(
            "user_name" to "Name",
            "user_modified_at" to "Modified At",
            "user_account" to "Account",
            "user_link_account" to "Create account",
        )
    )
    Column(verticalArrangement = Arrangement.spacedBy(space = 8.dp)) {
        UserCard(
            item = UserItem(user = User(modifiedAt = Instant.parse(input = "2026-11-04T10:00:00Z"), name = "Vitor Ribeiro")),
            enabled = false,
            links = { LinkSection(label = "user_account", items = persistentListOf(LinkItem(name = "vribeiro")), collapsible = false) }
        )
        UserCard(
            item = UserItem(user = User(name = "Vitor Ribeiro")),
            enabled = true,
            links = { LinkSection(label = "user_account", editing = true, collapsible = false, linkLabel = "user_link_account", onLinkClick = {}) }
        )
    }
}

@PreviewLightDark
@Composable
private fun UserCardLoadingPreview() = Preview {
    UserCard()
}
