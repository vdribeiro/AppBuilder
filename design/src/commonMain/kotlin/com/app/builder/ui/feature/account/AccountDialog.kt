package com.app.builder.ui.feature.account

import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.tooling.preview.PreviewLightDark
import androidx.compose.ui.unit.dp
import com.app.builder.ui.InjectTranslations
import com.app.builder.ui.Preview
import com.app.builder.ui.component.field.TextField
import com.app.builder.ui.component.overlay.PickerDialog

/**
 * A dialog taking up the whole screen to fill in a new login account: its username, its password, the role that matches its permissions, and its permissions.
 *
 * @param modifier The [Modifier] to be applied to the dialog's content.
 * @param title The title of the dialog, translated.
 * @param username The username of the account.
 * @param onUsernameChange Callback for when the username changes.
 * @param password The password of the account.
 * @param onPasswordChange Callback for when the password changes.
 * @param permissions The permissions of the account.
 * @param onPermissionToggled Callback for when a permission is toggled.
 * @param roles The roles that can be selected. Selecting one applies its permissions.
 * @param role The role that matches the permissions of the account, or `null` when no role matches.
 * @param onRoleSelected Callback for when a role is selected.
 * @param onSave Callback for when the save button is clicked.
 * @param onDismiss Callback for when the dialog is closed without saving.
 */
@Composable
fun AccountDialog(
    modifier: Modifier = Modifier,
    title: String = "",
    username: String = "",
    onUsernameChange: (String) -> Unit = {},
    password: String = "",
    onPasswordChange: (String) -> Unit = {},
    permissions: ImmutableList<PermissionItem> = persistentListOf(),
    onPermissionToggled: (PermissionItem) -> Unit = {},
    roles: ImmutableList<RoleItem> = persistentListOf(),
    role: RoleItem? = null,
    onRoleSelected: (RoleItem) -> Unit = {},
    onSave: () -> Unit = {},
    onDismiss: () -> Unit = {},
) {
    PickerDialog(
        modifier = modifier,
        title = title,
        onSave = onSave,
        onDismiss = onDismiss,
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(state = rememberScrollState())
                .padding(vertical = 8.dp)
        ) {
            TextField(
                label = "account_username",
                value = username,
                editing = true,
                onValueChange = onUsernameChange
            )
            TextField(
                label = "account_password",
                value = password,
                editing = true,
                onValueChange = onPasswordChange,
                keyboardType = KeyboardType.Password
            )
            RoleSelector(
                roles = roles,
                selected = role,
                onRoleSelected = onRoleSelected
            )
            PermissionSelector(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 8.dp),
                permissions = permissions,
                onPermissionToggled = onPermissionToggled
            )
        }
    }
}

@PreviewLightDark
@Composable
private fun AccountDialogPreview() = Preview {
    InjectTranslations(
        translations = mapOf(
            "user_link_account_title" to "Create account",
            "account_username" to "Username",
            "account_password" to "Password",
            "permission_title" to "Permissions",
            "permission_mine" to "Mine",
            "permission_all" to "All",
        )
    )
    AccountDialog(
        title = "user_link_account_title",
        username = "vribeiro",
        permissions = persistentListOf(
            PermissionItem(id = "TASK", name = "Task", actions = persistentListOf(PermissionActionItem(id = "READ", name = "Read", all = true), PermissionActionItem(id = "EDIT", name = "Edit", all = true))),
            PermissionItem(id = "USER", name = "User", actions = persistentListOf(PermissionActionItem(id = "READ", name = "Read", all = true), PermissionActionItem(id = "EDIT", name = "Edit", all = false))),
        )
    )
}
