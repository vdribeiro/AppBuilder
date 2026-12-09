package com.app.builder.ui.navigation.account

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlinx.coroutines.flow.first
import com.app.builder.Dependency.getUserDependency
import com.app.builder.core.config.ClientFlags
import com.app.builder.core.security.uuid
import com.app.builder.test.FakeData
import com.app.builder.test.TestCase
import com.app.builder.ui.navigation.Screen

class AccountListScreenStoreTest: TestCase() {

    override suspend fun beforeTest() {
        super.beforeTest()
        ClientFlags.set { it.copy(http = true, scheduler = true) }
    }

    /** Verifies that the account of the detail screen in the back stack is reported as the selected account. */
    @Test
    fun selectedAccountIsReported() = runUnitTest {
        val authenticatedUseCases = dependency.get()
            .getUserDependency(account = FakeData.adminAccount)
            .useCases
        val userUuid = uuid().toString()
        router.navigate(screen = Screen.AccountList)
        router.navigate(screen = Screen.AccountDetail(uuid = userUuid))

        val store = store { AccountListScreenStore(state = AccountListScreenState(), router = router, accountUseCases = authenticatedUseCases.accountUseCases) }
        val state = store.stateFlow.first { it.selectedUserUuid != null }

        assertEquals(expected = userUuid, actual = state.selectedUserUuid)
    }

    /** Verifies that selecting an account opens its detail screen on top of the list. */
    @Test
    fun selectAccountNavigatesToTheDetailScreen() = runUnitTest {
        val authenticatedUseCases = dependency.get()
            .getUserDependency(account = FakeData.adminAccount)
            .useCases
        val userUuid = uuid().toString()
        router.navigate(screen = Screen.AccountList)
        val store = store { AccountListScreenStore(state = AccountListScreenState(), router = router, accountUseCases = authenticatedUseCases.accountUseCases) }

        store.send(action = AccountListScreenAction.SelectAccount(userUuid = userUuid))

        store.stateFlow.first { router.backStack.lastOrNull() is Screen.AccountDetail }
        assertEquals(expected = listOf(Screen.AccountList, Screen.AccountDetail(uuid = userUuid)), actual = router.backStack.toList())
    }
}
