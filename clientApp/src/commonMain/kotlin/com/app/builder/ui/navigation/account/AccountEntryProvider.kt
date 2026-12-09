package com.app.builder.ui.navigation.account

import kotlinx.coroutines.flow.map
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation3.runtime.EntryProviderScope
import androidx.navigation3.runtime.NavKey
import com.app.builder.domain.gateway.UseCases
import com.app.builder.ui.component.account.accountFiltersStore
import com.app.builder.ui.component.session.SessionStore
import com.app.builder.ui.component.user.userFiltersStore
import com.app.builder.ui.component.user.userLinkPickerStore
import com.app.builder.ui.lifecycle.hostViewModel
import com.app.builder.ui.navigation.LocalRouter
import com.app.builder.ui.navigation.Screen
import com.app.builder.ui.navigation.scene.ListDetailSceneStrategy.Companion.detail
import com.app.builder.ui.navigation.scene.ListDetailSceneStrategy.Companion.list

/**
 * The account routes.
 *
 * @param useCases The use cases.
 */
fun EntryProviderScope<NavKey>.accountProvider(useCases: UseCases) {
    entry<Screen.AccountList>(metadata = list(group = "account")) {
        val router = LocalRouter.current
        AccountListScreen(
            sessionStore = hostViewModel(key = SessionStore.KEY) { SessionStore.get(useCases = useCases) },
            filtersStore = accountFiltersStore(),
            userFiltersStore = userFiltersStore(),
            userPickerStore = viewModel(key = "user_picker") {
                userLinkPickerStore(
                    userUseCases = useCases.userUseCases,
                    single = true,
                    excluded = useCases.accountUseCases.observeAccounts().map { accounts -> accounts.map { it.userUuid }.toSet() }
                )
            },
            store = viewModel { AccountListScreenStore(router = router, state = AccountListScreenState(), accountUseCases = useCases.accountUseCases) }
        )
    }
    entry<Screen.AccountDetail>(metadata = detail(group = "account")) {
        val router = LocalRouter.current
        AccountDetailScreen(
            sessionStore = hostViewModel(key = SessionStore.KEY) { SessionStore.get(useCases = useCases) },
            filtersStore = accountFiltersStore(),
            userFiltersStore = userFiltersStore(),
            userPickerStore = viewModel(key = "user_picker") {
                userLinkPickerStore(
                    userUseCases = useCases.userUseCases,
                    single = true,
                    excluded = useCases.accountUseCases.observeAccounts().map { accounts -> accounts.map { it.userUuid }.toSet() }
                )
            },
            store = viewModel {
                AccountDetailScreenStore(
                    state = AccountDetailScreenState(),
                    router = router,
                    userUseCases = useCases.userUseCases,
                    accountUseCases = useCases.accountUseCases,
                    authenticationUseCases = useCases.authenticationUseCases,
                    userUuid = it.uuid,
                    new = it.new
                )
            }
        )
    }
}
