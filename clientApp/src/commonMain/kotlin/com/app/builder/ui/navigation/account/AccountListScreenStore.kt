package com.app.builder.ui.navigation.account

import kotlinx.collections.immutable.toPersistentList
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.mapNotNull
import androidx.compose.runtime.snapshotFlow
import com.app.builder.core.flow.Dispatcher
import com.app.builder.core.telemetry.Telemetry
import com.app.builder.data.storage.AppFile
import com.app.builder.domain.gateway.account.AccountUseCases
import com.app.builder.ui.component.account.filtered
import com.app.builder.ui.component.account.toAccountItem
import com.app.builder.ui.navigation.Router
import com.app.builder.ui.navigation.Screen
import com.app.builder.ui.store.Store

/**
 * Store backing the account list, combining accounts with the shared action bar state to filter, sort, and select them.
 *
 * @param state Initial account list state.
 * @property router The router used for navigation.
 * @property accountUseCases Use cases used to observe accounts.
 */
class AccountListScreenStore(
    state: AccountListScreenState,
    private val router: Router,
    private val accountUseCases: AccountUseCases
): Store<AccountListScreenState, AccountListScreenAction>(initialState = state) {
    init {
        setup()
    }

    override fun reducer(state: AccountListScreenState, action: AccountListScreenAction) {
        super.reducer(state = state, action = action)
        when (action) {
            is AccountListScreenAction.SelectAccount -> selectAccount(action = action)
        }
    }

    /**
     * Observes accounts and keeps the displayed list in sync.
     *
     * @return The [Job] representing this execution.
     */
    private fun setup(): Job = launch(id = "setup") {
        Telemetry.info(tag = TAG, message = "Setup")

        val accountsFlow = accountUseCases.observeAccounts().toStateFlow(initialValue = emptyList())
        val actionBarDataFlow = AppFile.AccountPreferences.cache()
            .mapNotNull { it }
            .distinctUntilChanged()
        val selectedUuidFlow = snapshotFlow { (router.backStack.lastOrNull { it is Screen.AccountDetail } as? Screen.AccountDetail)?.uuid }
            .distinctUntilChanged()
        launch(id = "selectedAccount") {
            selectedUuidFlow.filterNotNull().collect { uuid -> updateState { it.copy(selectedUserUuid = uuid) } }
        }

        val accountsActionBarFlow = combine(
            flow = accountsFlow,
            flow2 = actionBarDataFlow,
        ) { accounts, actionBarData ->
            accounts to actionBarData
        }.mapLatest { [accounts, actionBarData] ->
            accounts.filtered(actionBarData = actionBarData) to actionBarData
        }

        combine(
            flow = accountsActionBarFlow,
            flow2 = selectedUuidFlow
        ) { [accounts, actionBar], selectedUuid ->
            accounts
                .map { it.toAccountItem(visibilityProperties = actionBar.visibleProperties, selectedUuid = selectedUuid) }
                .toPersistentList()
        }
            .flowOn(context = Dispatcher.Default)
            .observe(id = "filterAccounts") { accounts ->
                updateState { it.copy(accounts = accounts) }
                AppFile.AccountPreferences.saveCount(count = accounts.size)
            }

        Telemetry.info(tag = TAG, message = "Setup complete")
    }

    /**
     * Navigates to the detail screen of the selected account.
     *
     * @param action Action carrying the user UUID of the selected account.
     * @return The [Job] representing this execution.
     */
    private fun selectAccount(action: AccountListScreenAction.SelectAccount): Job = launch(id = "selectAccount") {
        router.navigate(screen = Screen.AccountDetail(uuid = action.userUuid), option = Router.NavOption.REPLACE_LAST)
    }

    companion object {
        private const val TAG = "AccountListScreenStore"
    }
}
