package com.app.builder.ui.showcase.feature.account

import kotlin.time.Instant
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.PreviewLightDark
import androidx.compose.ui.unit.dp
import com.app.builder.domain.account.Account
import com.app.builder.domain.user.User
import com.app.builder.ui.Preview
import com.app.builder.ui.core.button.Button
import com.app.builder.ui.core.text.Text
import com.app.builder.ui.feature.account.AccountCard
import com.app.builder.ui.feature.account.AccountDialog
import com.app.builder.ui.feature.account.AccountItem
import com.app.builder.ui.feature.account.ChangePassword
import com.app.builder.ui.feature.account.ChangePin
import com.app.builder.ui.feature.account.Login
import com.app.builder.ui.feature.account.PermissionActionItem
import com.app.builder.ui.feature.account.PermissionItem
import com.app.builder.ui.feature.account.PermissionSelector
import com.app.builder.ui.feature.user.UserItem
import com.app.builder.ui.showcase.ShowcaseSection

/** Displays the account cards, permission selector, account dialog, change password form and login form. */
@Composable
fun AccountShowcase() {
    Column(
        modifier = Modifier.padding(all = 16.dp),
        verticalArrangement = Arrangement.spacedBy(space = 32.dp),
    ) {
        ShowcaseSection(title = "Read-only account card") { AccountCardReadOnlyPreview() }
        ShowcaseSection(title = "Editable account card") { AccountCardEditablePreview() }
        ShowcaseSection(title = "Permission selector") { PermissionSelectorPreview() }
        ShowcaseSection(title = "Account dialog") { AccountDialogPreview() }
        ShowcaseSection(title = "Change password") { ChangePasswordPreview() }
        ShowcaseSection(title = "Change PIN") { ChangePinPreview() }
        ShowcaseSection(title = "Login") { LoginPreview() }
    }
}

/** The fixed instant the sample user and account were last modified at. */
private val MODIFIED_AT = Instant.parse(input = "2026-11-09T10:00:00Z")

/** The sample permissions: one entity readable and writable, one readable and one with neither. */
private val PERMISSIONS = persistentListOf(
    PermissionItem(id = "TASK", name = "Task", actions = persistentListOf(PermissionActionItem(id = "READ", name = "Read", all = true), PermissionActionItem(id = "EDIT", name = "Edit", all = true))),
    PermissionItem(id = "USER", name = "User", actions = persistentListOf(PermissionActionItem(id = "READ", name = "Read", all = true), PermissionActionItem(id = "EDIT", name = "Edit", all = false))),
    PermissionItem(id = "CONFIG", name = "Configurations", actions = persistentListOf(PermissionActionItem(id = "READ", name = "Read", all = false), PermissionActionItem(id = "EDIT", name = "Edit", all = false))),
)

/** Returns these permissions with the one of the same [PermissionItem.id] as [permission] replaced by it. */
private fun ImmutableList<PermissionItem>.toggle(permission: PermissionItem): ImmutableList<PermissionItem> =
    map { if (it.id == permission.id) permission else it }.toImmutableList()

/** Shows a read-only account card with its user and permissions. */
@Composable
private fun AccountCardReadOnlyPreview() {
    val user = remember { UserItem(user = User(modifiedAt = MODIFIED_AT, name = "Vitor Ribeiro"), account = true) }
    val item = remember {
        AccountItem(
            account = Account(userUuid = user.user.uuid, modifiedAt = MODIFIED_AT, username = "vribeiro"),
            permissions = PERMISSIONS
        )
    }
    AccountCard(
        user = user,
        item = item,
        enabled = false
    )
}

/** Shows an editable account card whose username, password and permissions follow what is typed and toggled. */
@Composable
private fun AccountCardEditablePreview() {
    val user = remember { UserItem(user = User(modifiedAt = MODIFIED_AT, name = "Vitor Ribeiro"), account = true) }
    var item by remember {
        mutableStateOf(
            value = AccountItem(
                account = Account(userUuid = user.user.uuid, modifiedAt = MODIFIED_AT, username = "vribeiro"),
                permissions = PERMISSIONS
            )
        )
    }
    var password by remember { mutableStateOf(value = "") }
    AccountCard(
        user = user,
        item = item,
        enabled = true,
        onUsernameChange = { item = item.copy(account = item.account.copy(username = it)) },
        password = password,
        onPasswordChange = { password = it },
        onPermissionToggled = { item = item.copy(permissions = item.permissions.toggle(permission = it)) }
    )
}

/** Shows a permission selector whose permissions follow what is toggled. */
@Composable
private fun PermissionSelectorPreview() {
    var permissions by remember { mutableStateOf<ImmutableList<PermissionItem>>(value = PERMISSIONS) }
    PermissionSelector(
        permissions = permissions,
        onPermissionToggled = { permissions = permissions.toggle(permission = it) }
    )
}

/** Shows a button that opens the account dialog, whose fields and permissions follow what is typed and toggled. */
@Composable
private fun AccountDialogPreview() {
    var showDialog by remember { mutableStateOf(value = false) }
    var username by remember { mutableStateOf(value = "") }
    var password by remember { mutableStateOf(value = "") }
    var permissions by remember { mutableStateOf<ImmutableList<PermissionItem>>(value = PERMISSIONS) }
    var result by remember { mutableStateOf<String?>(value = null) }

    Column(verticalArrangement = Arrangement.spacedBy(space = 8.dp)) {
        Button(text = "Open account dialog", onClick = { showDialog = true })
        result?.let { Text(text = "Result: $it") }
    }

    if (showDialog) {
        AccountDialog(
            title = "Create account",
            username = username,
            onUsernameChange = { username = it },
            password = password,
            onPasswordChange = { password = it },
            permissions = permissions,
            onPermissionToggled = { permissions = permissions.toggle(permission = it) },
            onSave = {
                result = "Saved $username"
                showDialog = false
            },
            onDismiss = {
                result = "Dismissed"
                showDialog = false
            }
        )
    }
}

/** Shows a change password form whose passwords follow what is typed. */
@Composable
private fun ChangePasswordPreview() {
    var currentPassword by remember { mutableStateOf(value = "") }
    var newPassword by remember { mutableStateOf(value = "") }
    var confirmPassword by remember { mutableStateOf(value = "") }
    ChangePassword(
        loading = false,
        currentPassword = currentPassword,
        onCurrentPasswordValueChange = { currentPassword = it },
        newPassword = newPassword,
        onNewPasswordValueChange = { newPassword = it },
        confirmPassword = confirmPassword,
        onConfirmPasswordValueChange = { confirmPassword = it },
        onSubmit = {}
    )
}

/** Shows a change PIN form whose PINs follow what is typed, of an account with a PIN that can be removed. */
@Composable
private fun ChangePinPreview() {
    var currentPin by remember { mutableStateOf(value = "") }
    var pin by remember { mutableStateOf(value = "") }
    var confirmPin by remember { mutableStateOf(value = "") }
    ChangePin(
        loading = false,
        pinSet = true,
        currentPin = currentPin,
        onCurrentPinValueChange = { currentPin = it },
        pin = pin,
        onPinValueChange = { pin = it },
        confirmPin = confirmPin,
        onConfirmPinValueChange = { confirmPin = it },
        onSubmit = {},
        onRemove = {}
    )
}

/** Shows a login form whose username and password follow what is typed. */
@Composable
private fun LoginPreview() {
    var username by remember { mutableStateOf(value = "") }
    var password by remember { mutableStateOf(value = "") }
    Login(
        loading = false,
        username = username,
        onUsernameValueChange = { username = it },
        password = password,
        onPasswordValueChange = { password = it },
        onSubmit = {}
    )
}

/** Previews [AccountShowcase] in light and dark themes. */
@PreviewLightDark
@Composable
private fun AccountShowcasePreview() = Preview {
    AccountShowcase()
}
