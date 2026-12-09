package com.app.builder.ui.navigation.account

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.tooling.preview.PreviewLightDark
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.app.builder.domain.EntityType
import com.app.builder.domain.User
import com.app.builder.ui.InjectTranslations
import com.app.builder.ui.Preview
import com.app.builder.ui.component.actionbar.ActionBar
import com.app.builder.ui.component.filters.FiltersAction
import com.app.builder.ui.component.filters.FiltersState
import com.app.builder.ui.component.link.LinkPickerAction
import com.app.builder.ui.component.link.LinkPickerState
import com.app.builder.ui.component.list.AccountList
import com.app.builder.ui.component.list.UserItem
import com.app.builder.ui.component.navigation.Navigation
import com.app.builder.ui.component.navigation.NavigationRoute
import com.app.builder.ui.component.session.SessionState
import com.app.builder.ui.component.user.UserLinkPicker
import com.app.builder.ui.navigation.LocalRouter
import com.app.builder.ui.navigation.Router
import com.app.builder.ui.navigation.Screen
import com.app.builder.ui.navigation.authenticatedScreen
import com.app.builder.ui.screen.Screen
import com.app.builder.ui.store.Store
import com.app.builder.ui.store.previewStore

/**
 * The user-facing Account List Screen, showing the list of login accounts.
 *
 * @param sessionStore The session store shared by every screen.
 * @param filtersStore The account filters.
 * @param userFiltersStore The user list filters, applied to the picker of the user a new account is for.
 * @param userPickerStore Provides the state of the picker of the user a new account is for, and receives its actions.
 * @param store Provides the account list state and receives its actions.
 */
@Composable
fun AccountListScreen(
    sessionStore: Store<SessionState, Unit>,
    filtersStore: Store<FiltersState, FiltersAction>,
    userFiltersStore: Store<FiltersState, FiltersAction>,
    userPickerStore: Store<LinkPickerState<User, UserItem>, LinkPickerAction>,
    store: Store<AccountListScreenState, AccountListScreenAction>
) {
    val state by store.stateFlow.collectAsStateWithLifecycle()

    val router = LocalRouter.current

    Screen(
        onBackClick = { router.back(fallback = authenticatedScreen) },
        topBar = {
            ActionBar(
                sessionStore = sessionStore,
                filtersStore = filtersStore,
                entityType = EntityType.ACCOUNT,
                onAddClick = { userPickerStore.send(action = LinkPickerAction.Open(picked = emptySet())) },
            )
        },
        bottomBar = { Navigation(sessionStore = sessionStore, selected = NavigationRoute.ACCOUNT) },
    ) {
        AccountList(
            items = state.accounts,
            scrollToUuid = state.selectedUserUuid,
            onClick = { store.send(action = AccountListScreenAction.SelectAccount(userUuid = it.userUuid)) }
        )
    }

    UserLinkPicker(
        store = userPickerStore,
        filtersStore = userFiltersStore,
        title = "account_pick_user_title",
        onConfirm = { users ->
            users.firstOrNull()?.let { router.navigate(screen = Screen.AccountDetail(uuid = it.uuid.toString(), new = true), option = Router.NavOption.REPLACE_LAST) }
        }
    )
}

@PreviewLightDark
@Composable
private fun AccountListScreenPreview() = Preview {
    InjectTranslations(
        translations = mapOf(
            "account_username" to "Username"
        )
    )
    AccountListScreen(
        sessionStore = previewStore(initialState = SessionState()),
        filtersStore = previewStore(initialState = FiltersState()),
        userFiltersStore = previewStore(initialState = FiltersState()),
        userPickerStore = previewStore(initialState = LinkPickerState()),
        store = previewStore(initialState = AccountListScreenState())
    )
}
