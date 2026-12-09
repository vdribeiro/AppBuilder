package com.app.builder.ui.navigation.user

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlinx.coroutines.flow.first
import com.app.builder.Dependency.getUserDependency
import com.app.builder.core.config.ClientFlags
import com.app.builder.core.security.uuid
import com.app.builder.test.FakeData
import com.app.builder.test.TestCase
import com.app.builder.ui.navigation.Screen

class UserListScreenStoreTest: TestCase() {

    override suspend fun beforeTest() {
        super.beforeTest()
        ClientFlags.set { it.copy(http = true, scheduler = true) }
    }

    /** Verifies that the user of the detail screen in the back stack is reported as the selected user. */
    @Test
    fun selectedUserIsReported() = runUnitTest {
        val authenticatedUseCases = dependency.get()
            .getUserDependency(account = FakeData.adminAccount)
            .useCases
        val userUuid = uuid().toString()
        router.navigate(screen = Screen.UserList)
        router.navigate(screen = Screen.UserDetail(uuid = userUuid))

        val store = store { UserListScreenStore(state = UserListScreenState(), router = router, userUseCases = authenticatedUseCases.userUseCases, accountUseCases = authenticatedUseCases.accountUseCases) }
        val state = store.stateFlow.first { it.selectedUserUuid != null }

        assertEquals(expected = userUuid, actual = state.selectedUserUuid)
    }

    /** Verifies that selecting a user opens its detail screen on top of the list. */
    @Test
    fun selectUserNavigatesToTheDetailScreen() = runUnitTest {
        val authenticatedUseCases = dependency.get()
            .getUserDependency(account = FakeData.adminAccount)
            .useCases
        val userUuid = uuid().toString()
        router.navigate(screen = Screen.UserList)
        val store = store { UserListScreenStore(state = UserListScreenState(), router = router, userUseCases = authenticatedUseCases.userUseCases, accountUseCases = authenticatedUseCases.accountUseCases) }

        store.send(action = UserListScreenAction.SelectUser(userUuid = userUuid))

        store.stateFlow.first { router.backStack.lastOrNull() is Screen.UserDetail }
        assertEquals(expected = listOf(Screen.UserList, Screen.UserDetail(uuid = userUuid)), actual = router.backStack.toList())
    }

    /** Verifies that the users with an account are listed with it while the accounts client feature flag is on, and without it while the flag is off. */
    @Test
    fun accountsAreListedWithTheirUsers() = runUnitTest {
        val useCases = dependency.get()
            .getUserDependency(account = FakeData.adminAccount)
            .useCases
        useCases.authenticationUseCases.login(credentials = FakeData.adminCredentials)
        useCases.accountUseCases.createAccount(registrationForm = FakeData.registrationForm)
        router.navigate(screen = Screen.UserList)

        val store = store { UserListScreenStore(state = UserListScreenState(), router = router, userUseCases = useCases.userUseCases, accountUseCases = useCases.accountUseCases) }
        val withoutAccounts = store.stateFlow.first { state -> state.users.any { it.uuid == FakeData.user.uuid.toString() } }
        assertEquals(expected = null, actual = withoutAccounts.users.first { it.uuid == FakeData.user.uuid.toString() }.account)

        ClientFlags.set { it.copy(accounts = true) }
        val withAccounts = store.stateFlow.first { state -> state.users.any { it.uuid == FakeData.user.uuid.toString() && it.account != null } }
        assertEquals(expected = true, actual = withAccounts.users.first { it.uuid == FakeData.user.uuid.toString() }.account)
    }
}
