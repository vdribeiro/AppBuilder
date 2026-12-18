package com.app.builder.ui.navigation.account

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.tooling.preview.PreviewLightDark
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.app.builder.domain.EntityType
import com.app.builder.domain.account.Account
import com.app.builder.domain.user.User
import com.app.builder.ui.InjectTranslations
import com.app.builder.ui.LocalTypography
import com.app.builder.ui.Preview
import com.app.builder.ui.component.actionbar.ActionBar
import com.app.builder.ui.component.navigation.Navigation
import com.app.builder.ui.component.navigation.NavigationRoute
import com.app.builder.ui.core.button.Button
import com.app.builder.ui.core.overlay.Dialog
import com.app.builder.ui.core.overlay.Snackbar
import com.app.builder.ui.core.text.Text
import com.app.builder.ui.feature.account.AccountCard
import com.app.builder.ui.feature.account.AccountItem
import com.app.builder.ui.feature.account.RoleDeleteDialog
import com.app.builder.ui.feature.account.RoleSaveDialog
import com.app.builder.ui.feature.account.SessionState
import com.app.builder.ui.feature.account.toRoleItem
import com.app.builder.ui.feature.account.toRoleItems
import com.app.builder.ui.feature.user.UserItem
import com.app.builder.ui.getTranslation
import com.app.builder.ui.navigation.LocalRouter
import com.app.builder.ui.screen.Screen
import com.app.builder.ui.store.Store
import com.app.builder.ui.store.previewStore

/**
 * The Account Screen, showing the login account of a user: its username, the ways it can log in and its permissions.
 * The delete toggle of the action bar disables the account and activates it again.
 * On the current user's own account the permissions and the login methods cannot be edited and there is no delete toggle.
 * On another user's active account, a user who can edit accounts can reset its password, while the account can log in with it, and its PIN, while the account has a tag. Each reset is confirmed first, and the temporary password or PIN is then shown once.
 * The tag login choice, which sets whether the account's tag is enough to log in or also needs its PIN, is shown above the permissions while the account can log in with a tag, and is editable whenever the permissions are.
 * The account's own user, and any user who can edit accounts, can remove the account's tag after confirming it.
 *
 * @param sessionStore The session store shared by every screen.
 * @param store Provides the account state and receives its actions.
 */
@Composable
fun AccountScreen(
    sessionStore: Store<SessionState, Unit>,
    store: Store<AccountScreenState, AccountScreenAction>,
) {
    val state by store.stateFlow.collectAsStateWithLifecycle()
    val account = state.item?.account
    val roles = remember(key1 = state.roles) { state.roles.toRoleItems() }
    val role = state.role
    val stored = state.savedAccount != null
    val disabled = account?.deletedAt != null

    val router = LocalRouter.current

    Screen(
        onBackClick = { router.back() },
        topBar = {
            ActionBar(
                sessionStore = sessionStore,
                entityType = EntityType.ACCOUNT,
                deleted = disabled,
                onEditClick = if (stored && !state.editing && !disabled) {
                    { store.send(action = AccountScreenAction.Edit) }
                } else null,
                onSaveClick = if (state.editing) {
                    { store.send(action = AccountScreenAction.Save) }
                } else null,
                onCancelClick = if (state.editing) {
                    { store.send(action = AccountScreenAction.Cancel) }
                } else null,
                onDeleteClick = if (stored && !state.editing && !state.own) {
                    { store.send(action = if (it) AccountScreenAction.Delete else AccountScreenAction.Restore) }
                } else null,
            )
        },
        bottomBar = { Navigation(sessionStore = sessionStore, selected = NavigationRoute.USER) },
        snackbarHost = {
            state.message?.let {
                Snackbar(
                    message = getTranslation(key = it),
                    onDismiss = { store.send(action = AccountScreenAction.DismissMessage) }
                )
            }
        },
    ) {
        Column(modifier = Modifier.fillMaxSize().verticalScroll(state = rememberScrollState())) {
            AccountCard(
                user = state.user,
                item = state.item,
                enabled = state.editing && state.accountWritable,
                permissionsEnabled = state.editing && state.accountWritable && !state.own,
                onUsernameChange = { store.send(action = AccountScreenAction.ChangeUsername(username = it)) },
                onPermissionToggled = { store.send(action = AccountScreenAction.TogglePermission(permission = it)) },
                roles = roles,
                role = remember(key1 = role) { role?.toRoleItem() },
                onRoleSelected = { store.send(action = AccountScreenAction.SelectRole(roleUuid = it.id)) },
                onRoleSaveClick = if (state.editing && state.accountWritable) {
                    { store.send(action = AccountScreenAction.OpenRoleSaveDialog) }
                } else null,
                onRoleDeleteClick = if (state.editing && state.accountWritable) {
                    { store.send(action = AccountScreenAction.OpenRoleDeleteDialog) }
                } else null,
                onLoginMethodChange = { loginMethod, allowed -> store.send(action = AccountScreenAction.ToggleLoginMethod(loginMethod = loginMethod, allowed = allowed)) },
                onTagLoginTierChange = { store.send(action = AccountScreenAction.ChangeTagLoginTier(tier = it)) },
                actions = {
                    if (state.passwordResettable && !state.editing) Button(
                        modifier = Modifier
                            .testTag(tag = "account_reset_password")
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 4.dp),
                        text = getTranslation(key = "account_reset_password"),
                        loading = state.resettingPassword,
                        onClick = { store.send(action = AccountScreenAction.OpenResetPasswordDialog) }
                    )
                    if (state.pinResettable && !state.editing) Button(
                        modifier = Modifier
                            .testTag(tag = "account_reset_pin")
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 4.dp),
                        text = getTranslation(key = "account_reset_pin"),
                        loading = state.resettingPin,
                        onClick = { store.send(action = AccountScreenAction.OpenResetPinDialog) }
                    )
                    if (state.tagRemovable && !state.editing) Button(
                        modifier = Modifier
                            .testTag(tag = "account_remove_tag")
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 4.dp),
                        text = getTranslation(key = "account_remove_tag"),
                        loading = state.removingTag,
                        onClick = { store.send(action = AccountScreenAction.OpenRemoveTagDialog) }
                    )
                },
            )
        }
    }

    state.roleSaveDialog?.let { form ->
        RoleSaveDialog(
            name = form.name,
            onNameChange = { store.send(action = AccountScreenAction.ChangeRoleName(name = it)) },
            description = form.description,
            onDescriptionChange = { store.send(action = AccountScreenAction.ChangeRoleDescription(description = it)) },
            nameTaken = state.roleNameTaken,
            samePermissions = state.roleSamePermissions,
            onConfirm = { store.send(action = AccountScreenAction.SaveRole) },
            onDismiss = { store.send(action = AccountScreenAction.DismissRoleSaveDialog) },
        )
    }

    if (state.roleDeleteDialogOpen && role != null) RoleDeleteDialog(
        name = role.name,
        onConfirm = { store.send(action = AccountScreenAction.DeleteRole) },
        onDismiss = { store.send(action = AccountScreenAction.DismissRoleDeleteDialog) },
    )

    if (state.removeTagDialogOpen) Dialog(
        modifier = Modifier.testTag(tag = "remove_tag_dialog"),
        title = getTranslation(key = "account_remove_tag_title"),
        text = getTranslation(key = "account_remove_tag_text", args = arrayOf(state.user?.user?.name ?: account?.username.orEmpty())),
        confirmText = getTranslation(key = "account_remove_tag_confirm"),
        dismissText = getTranslation(key = "account_remove_tag_cancel"),
        onConfirm = { store.send(action = AccountScreenAction.RemoveTag) },
        onDismiss = { store.send(action = AccountScreenAction.DismissRemoveTagDialog) },
    )

    if (state.resetPasswordDialogOpen) Dialog(
        modifier = Modifier.testTag(tag = "reset_password_dialog"),
        title = getTranslation(key = "account_reset_password_title"),
        text = getTranslation(key = "account_reset_password_text", args = arrayOf(state.user?.user?.name ?: account?.username.orEmpty())),
        confirmText = getTranslation(key = "account_reset_password_confirm"),
        dismissText = getTranslation(key = "account_reset_password_cancel"),
        onConfirm = { store.send(action = AccountScreenAction.ResetPassword) },
        onDismiss = { store.send(action = AccountScreenAction.DismissResetPasswordDialog) },
    )

    if (state.resetPinDialogOpen) Dialog(
        modifier = Modifier.testTag(tag = "reset_pin_dialog"),
        title = getTranslation(key = "account_reset_pin_title"),
        text = getTranslation(key = "account_reset_pin_text", args = arrayOf(state.user?.user?.name ?: account?.username.orEmpty())),
        confirmText = getTranslation(key = "account_reset_pin_confirm"),
        dismissText = getTranslation(key = "account_reset_pin_cancel"),
        onConfirm = { store.send(action = AccountScreenAction.ResetPin) },
        onDismiss = { store.send(action = AccountScreenAction.DismissResetPinDialog) },
    )

    state.temporaryPin?.let { temporaryPin ->
        Dialog(
            modifier = Modifier.testTag(tag = "temporary_pin_dialog"),
            title = getTranslation(key = "account_temporary_pin_title"),
            text = getTranslation(key = "account_temporary_pin_text"),
            confirmText = getTranslation(key = "account_temporary_pin_done"),
            onConfirm = { store.send(action = AccountScreenAction.DismissTemporaryPin) },
            onDismiss = { store.send(action = AccountScreenAction.DismissTemporaryPin) },
            onDismissRequest = {},
        ) {
            Text(
                modifier = Modifier.testTag(tag = "temporary_pin"),
                text = temporaryPin,
                style = LocalTypography.current.headlineSmall,
                selectable = true
            )
        }
    }

    state.temporaryPassword?.let { temporaryPassword ->
        Dialog(
            modifier = Modifier.testTag(tag = "temporary_password_dialog"),
            title = getTranslation(key = "account_temporary_password_title"),
            text = getTranslation(key = "account_temporary_password_text"),
            confirmText = getTranslation(key = "account_temporary_password_done"),
            onConfirm = { store.send(action = AccountScreenAction.DismissTemporaryPassword) },
            onDismiss = { store.send(action = AccountScreenAction.DismissTemporaryPassword) },
            onDismissRequest = {},
        ) {
            Text(
                modifier = Modifier.testTag(tag = "temporary_password"),
                text = temporaryPassword,
                style = LocalTypography.current.headlineSmall,
                selectable = true
            )
        }
    }
}

@PreviewLightDark
@Composable
private fun AccountScreenPreview() = Preview {
    InjectTranslations(
        translations = mapOf(
            "user_name" to "Name",
            "account_username" to "Username",
        )
    )
    val user = User(name = "Vitor Ribeiro")
    val account = Account(userUuid = user.uuid, username = "vribeiro")
    AccountScreen(
        sessionStore = previewStore(initialState = SessionState()),
        store = previewStore(initialState = AccountScreenState(user = UserItem(user = user), item = AccountItem(account = account), savedAccount = account))
    )
}
