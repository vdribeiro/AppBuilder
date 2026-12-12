package com.app.builder.ui.navigation.account

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.PreviewLightDark
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.app.builder.domain.Account
import com.app.builder.domain.EntityType
import com.app.builder.domain.User
import com.app.builder.ui.InjectTranslations
import com.app.builder.ui.Preview
import com.app.builder.ui.component.account.toPermissionItems
import com.app.builder.ui.component.actionbar.ActionBar
import com.app.builder.ui.component.navigation.Navigation
import com.app.builder.ui.component.navigation.NavigationRoute
import com.app.builder.ui.component.session.SessionState
import com.app.builder.ui.core.image.Image
import com.app.builder.ui.core.overlay.Snackbar
import com.app.builder.ui.feature.account.AccountCard
import com.app.builder.ui.getTranslation
import com.app.builder.ui.navigation.LocalRouter
import com.app.builder.ui.screen.Screen
import com.app.builder.ui.store.Store
import com.app.builder.ui.store.previewStore

/**
 * The Account Screen, showing the login account of a user: its username and its permissions.
 * The delete toggle of the action bar disables the account and activates it again.
 * On the current user's own account the permissions cannot be edited and there is no delete toggle.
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
    val user = state.user
    val account = state.account
    val stored = state.savedAccount != null
    val disabled = account?.deletedAt != null
    val permissions = remember(key1 = account?.permissions) { account?.permissions?.toPermissionItems() }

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
                enabled = state.editing && state.accountWritable,
                permissionsEnabled = state.editing && state.accountWritable && !state.own,
                name = user?.name,
                avatar = user?.avatar?.let { Image(url = it) },
                username = account?.username,
                onUsernameChange = { store.send(action = AccountScreenAction.ChangeUsername(username = it)) },
                permissions = permissions,
                onPermissionToggled = { store.send(action = AccountScreenAction.TogglePermission(permission = it)) },
                userUuid = account?.userUuid?.toString(),
                modifiedAt = account?.modifiedAt?.toString(),
                deletedAt = account?.deletedAt?.toString(),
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
        store = previewStore(initialState = AccountScreenState(user = user, account = account, savedAccount = account))
    )
}
