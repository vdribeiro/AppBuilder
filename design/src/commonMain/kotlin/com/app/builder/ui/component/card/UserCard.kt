package com.app.builder.ui.component.card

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
import com.app.builder.ui.InjectTranslations
import com.app.builder.ui.Preview
import com.app.builder.ui.component.field.LinkItem
import com.app.builder.ui.component.field.LinkSection
import com.app.builder.ui.component.field.MetadataSection
import com.app.builder.ui.component.field.TextField
import com.app.builder.ui.component.image.Avatar
import com.app.builder.ui.core.card.Card
import com.app.builder.ui.core.image.Image
import com.app.builder.ui.getDateTime

/**
 * A user card, with the user's avatar and name on top, followed by a line about their account when there is something to say about it, and their links. Only the properties that are not `null` are shown.
 *
 * @param modifier The [Modifier] to be applied to the root layout.
 * @param enabled Whether the user's properties can be edited.
 * @param uuid The UUID of the user.
 * @param modifiedAt The modification timestamp of the user, as a UTC ISO-8601 string shown as a localized date-time.
 * @param deletedAt The deletion timestamp of the user, as a UTC ISO-8601 string shown as a localized date-time.
 * @param name The name of the user.
 * @param onNameChange Callback for when the name changes.
 * @param avatar The avatar image of the user, falling back to the initials of [name].
 * @param links A slot rendered below the name, typically a [LinkSection].
 */
@Composable
fun UserCard(
    modifier: Modifier = Modifier,
    enabled: Boolean = false,
    uuid: String? = null,
    modifiedAt: String? = null,
    deletedAt: String? = null,
    name: String? = null,
    onNameChange: (String) -> Unit = {},
    avatar: Image? = null,
    links: @Composable () -> Unit = {},
) {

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
                Avatar(name = name, image = avatar, contentDescription = name, size = 56.dp)
                name?.let {
                    TextField(
                        modifier = Modifier.weight(weight = 1f),
                        label = "user_name",
                        value = it,
                        editing = enabled,
                        onValueChange = onNameChange
                    )
                }
            }
            links()
            MetadataSection(
                entries = persistentListOf(
                    "user_uuid" to uuid,
                    "user_modified_at" to modifiedAt?.let { getDateTime(utc = it) },
                    "user_deleted_at" to deletedAt?.let { getDateTime(utc = it) },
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
            enabled = false,
            name = "Vitor Ribeiro",
            modifiedAt = "2026-11-04T10:00:00Z",
            links = { LinkSection(label = "user_account", items = persistentListOf(LinkItem(name = "vribeiro"))) }
        )
        UserCard(
            enabled = true,
            name = "Vitor Ribeiro",
            links = { LinkSection(label = "user_account", editing = true, linkLabel = "user_link_account", onLinkClick = {}) }
        )
    }
}
