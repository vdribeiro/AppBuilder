package com.app.builder.ui.component.card

import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.tooling.preview.PreviewLightDark
import androidx.compose.ui.unit.dp
import com.app.builder.ui.InjectTranslations
import com.app.builder.ui.Preview
import com.app.builder.ui.component.button.PermissionItem
import com.app.builder.ui.component.button.PermissionSelector
import com.app.builder.ui.component.field.MetadataSection
import com.app.builder.ui.component.field.TextField
import com.app.builder.ui.component.image.Avatar
import com.app.builder.ui.core.card.Card
import com.app.builder.ui.core.divider.Divider
import com.app.builder.ui.core.image.Image
import com.app.builder.ui.getDateTime

/**
 * An account card, with the avatar and name of the user it belongs to on top, followed below a divider by the account's username, password and permissions. Only the properties that are not `null` are shown.
 *
 * @param modifier The [Modifier] to be applied to the root layout.
 * @param enabled Whether the account's properties can be edited.
 * @param permissionsEnabled Whether the permissions can be edited, which follows [enabled] unless given.
 * @param name The name of the user the account belongs to, which is never editable.
 * @param avatar The avatar image of the user, falling back to the initials of [name].
 * @param username The username of the account, or `null` to hide it.
 * @param onUsernameChange Callback for when the username changes.
 * @param password The password of a new account, or `null` to hide it.
 * @param onPasswordChange Callback for when the password changes.
 * @param permissions The permissions of the account, or `null` to hide them.
 * @param onPermissionToggled Callback for when a permission is toggled.
 * @param userUuid The UUID of the user the account belongs to.
 * @param modifiedAt The modification timestamp of the account, as a UTC ISO-8601 string shown as a localized date-time.
 * @param deletedAt The timestamp the account was disabled at, as a UTC ISO-8601 string shown as a localized date-time.
 */
@Composable
fun AccountCard(
    modifier: Modifier = Modifier,
    enabled: Boolean = false,
    permissionsEnabled: Boolean = enabled,
    name: String? = null,
    avatar: Image? = null,
    username: String? = null,
    onUsernameChange: (String) -> Unit = {},
    password: String? = null,
    onPasswordChange: (String) -> Unit = {},
    permissions: ImmutableList<PermissionItem>? = null,
    onPermissionToggled: (PermissionItem) -> Unit = {},
    userUuid: String? = null,
    modifiedAt: String? = null,
    deletedAt: String? = null,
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
                        editing = false,
                    )
                }
            }
            Divider(modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp))
            username?.let {
                TextField(
                    label = "account_username",
                    value = it,
                    editing = enabled,
                    onValueChange = onUsernameChange
                )
            }
            password?.let {
                TextField(
                    label = "account_password",
                    value = it,
                    editing = enabled,
                    onValueChange = onPasswordChange,
                    keyboardType = KeyboardType.Password
                )
            }
            permissions?.let {
                PermissionSelector(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    enabled = permissionsEnabled,
                    permissions = it,
                    onPermissionToggled = onPermissionToggled
                )
            }
            MetadataSection(
                entries = persistentListOf(
                    "account_user_uuid" to userUuid,
                    "account_modified_at" to modifiedAt?.let { getDateTime(utc = it) },
                    "account_deleted_at" to deletedAt?.let { getDateTime(utc = it) },
                )
            )
        }
    }
}

@PreviewLightDark
@Composable
private fun AccountCardPreview() = Preview {
    InjectTranslations(
        translations = mapOf(
            "user_name" to "Name",
            "account_username" to "Username",
            "account_password" to "Password",
            "account_modified_at" to "Modified At",
            "permission_title" to "Permissions",
            "permission_read" to "Read",
            "permission_write" to "Write",
        )
    )
    Column(verticalArrangement = Arrangement.spacedBy(space = 8.dp)) {
        AccountCard(
            enabled = false,
            name = "Vitor Ribeiro",
            username = "vribeiro",
            modifiedAt = "2026-11-04T10:00:00Z"
        )
        AccountCard(
            enabled = true,
            name = "Vitor Ribeiro",
            username = "vribeiro",
            password = "",
            permissions = persistentListOf(
                PermissionItem(id = "TASK", name = "Task", read = true, write = true),
                PermissionItem(id = "USER", name = "User", read = true),
            )
        )
    }
}
