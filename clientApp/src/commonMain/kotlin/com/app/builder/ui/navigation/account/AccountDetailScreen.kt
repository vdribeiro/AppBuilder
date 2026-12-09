package com.app.builder.ui.navigation.account

import kotlinx.collections.immutable.persistentListOf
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
import com.app.builder.ui.LocalSplitScreen
import com.app.builder.ui.Preview
import com.app.builder.ui.component.actionbar.ActionBar
import com.app.builder.ui.component.card.AccountCard
import com.app.builder.ui.component.field.LinkItem
import com.app.builder.ui.component.field.LinkSection
import com.app.builder.ui.component.filters.FiltersAction
import com.app.builder.ui.component.filters.FiltersState
import com.app.builder.ui.component.navigation.Navigation
import com.app.builder.ui.component.navigation.NavigationRoute
import com.app.builder.ui.component.session.SessionState
import com.app.builder.ui.core.overlay.Snackbar
import com.app.builder.ui.getTranslation
import com.app.builder.ui.navigation.LocalRouter
import com.app.builder.ui.navigation.Screen
import com.app.builder.ui.screen.Screen
import com.app.builder.ui.store.Store
import com.app.builder.ui.store.previewStore

/**
 * The Account Detail Screen, showing the login account of a user: its username, its permissions and, while it is being created, its password.
 * The delete toggle of the action bar disables the account and activates it again.
 *
 * @param sessionStore The session store shared by every screen.
 * @param filtersStore The account filters shared by every account screen, shown when the account list is beside this screen.
 * @param store Provides the account detail state and receives its actions.
 */
@Composable
fun AccountDetailScreen(
    sessionStore: Store<SessionState, Unit>,
    filtersStore: Store<FiltersState, FiltersAction>,
    store: Store<AccountDetailScreenState, AccountDetailScreenAction>,
) {
    val state by store.stateFlow.collectAsStateWithLifecycle()
    val user = state.user
    val account = state.account
    val stored = state.savedAccount != null
    val disabled = account?.deletedAt != null
    val permissions = remember(key1 = account?.permissions) { account?.toPermissionItems() }

    val router = LocalRouter.current
    val splitScreen = LocalSplitScreen.current

    Screen(
        onBackClick = { router.back() },
        topBar = {
            ActionBar(
                sessionStore = sessionStore,
                filtersStore = filtersStore.takeIf { splitScreen },
                entityType = EntityType.ACCOUNT,
                deleted = disabled,
                onEditClick = if (stored && !state.editing && !disabled) {
                    { store.send(action = AccountDetailScreenAction.Edit) }
                } else null,
                onSaveClick = if (state.editing) {
                    { store.send(action = AccountDetailScreenAction.Save) }
                } else null,
                onCancelClick = if (state.editing) {
                    { store.send(action = AccountDetailScreenAction.Cancel) }
                } else null,
                onDeleteClick = if (stored && !state.editing) {
                    { store.send(action = if (it) AccountDetailScreenAction.Delete else AccountDetailScreenAction.Restore) }
                } else null,
            )
        },
        bottomBar = { Navigation(sessionStore = sessionStore, selected = NavigationRoute.ACCOUNT) },
        snackbarHost = {
            state.message?.let {
                Snackbar(
                    message = getTranslation(key = it, args = state.messageArgs.toTypedArray()),
                    onDismiss = { store.send(action = AccountDetailScreenAction.DismissMessage) }
                )
            }
        },
    ) {
        Column(modifier = Modifier.fillMaxSize().verticalScroll(state = rememberScrollState())) {
            AccountCard(
                enabled = state.editing && state.accountWritable,
                username = account?.username,
                onUsernameChange = { store.send(action = AccountDetailScreenAction.ChangeUsername(username = it)) },
                password = state.password.takeIf { account != null && !stored },
                onPasswordChange = { store.send(action = AccountDetailScreenAction.ChangePassword(password = it)) },
                permissions = permissions,
                onPermissionToggled = { store.send(action = AccountDetailScreenAction.TogglePermission(permission = it)) },
                links = {
                    if (user != null && state.userReadable) LinkSection(
                        label = "account_user",
                        items = persistentListOf(LinkItem(uuid = user.uuid.toString(), name = user.name, deleted = user.deletedAt != null)),
                        onClick = { item -> router.navigate(screen = Screen.UserDetail(uuid = item.uuid)) }
                    )
                },
                userUuid = account?.userUuid?.toString(),
                modifiedAt = account?.modifiedAt?.toString(),
                deletedAt = account?.deletedAt?.toString(),
            )
        }
    }
}

@PreviewLightDark
@Composable
private fun AccountDetailScreenPreview() = Preview {
    InjectTranslations(
        translations = mapOf(
            "account_username" to "Username",
        )
    )
    val user = User(name = "Vitor Ribeiro")
    val account = Account(userUuid = user.uuid, username = "vribeiro")
    AccountDetailScreen(
        sessionStore = previewStore(initialState = SessionState()),
        filtersStore = previewStore(initialState = FiltersState()),
        store = previewStore(initialState = AccountDetailScreenState(user = user, account = account, savedAccount = account))
    )
}
