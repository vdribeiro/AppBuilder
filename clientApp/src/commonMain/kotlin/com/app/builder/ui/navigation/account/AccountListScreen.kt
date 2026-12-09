package com.app.builder.ui.navigation.account

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.tooling.preview.PreviewLightDark
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.app.builder.domain.EntityType
import com.app.builder.ui.InjectTranslations
import com.app.builder.ui.Preview
import com.app.builder.ui.component.actionbar.ActionBar
import com.app.builder.ui.component.filters.FiltersAction
import com.app.builder.ui.component.filters.FiltersState
import com.app.builder.ui.component.list.AccountList
import com.app.builder.ui.component.navigation.Navigation
import com.app.builder.ui.component.navigation.NavigationRoute
import com.app.builder.ui.component.session.SessionState
import com.app.builder.ui.navigation.LocalRouter
import com.app.builder.ui.navigation.authenticatedScreen
import com.app.builder.ui.screen.Screen
import com.app.builder.ui.store.Store
import com.app.builder.ui.store.previewStore

/**
 * The user-facing Account List Screen, showing the list of login accounts.
 *
 * @param sessionStore The session store shared by every screen.
 * @param filtersStore The account filters.
 * @param store Provides the account list state and receives its actions.
 */
@Composable
fun AccountListScreen(
    sessionStore: Store<SessionState, Unit>,
    filtersStore: Store<FiltersState, FiltersAction>,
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
        store = previewStore(initialState = AccountListScreenState())
    )
}
