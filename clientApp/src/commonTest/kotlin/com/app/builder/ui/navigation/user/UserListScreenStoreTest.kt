package com.app.builder.ui.navigation.user

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlinx.coroutines.flow.first
import com.app.builder.Dependency.getUserDependency
import com.app.builder.core.config.ClientFlags
import com.app.builder.core.security.uuid
import com.app.builder.data.storage.AppFile
import com.app.builder.domain.user.User.Property
import com.app.builder.test.FakeData
import com.app.builder.test.TestCase
import com.app.builder.ui.feature.user.userFilterDefaults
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

        val store = store {
            UserListScreenStore(
                state = UserListScreenState(),
                router = router,
                userUseCases = authenticatedUseCases.userUseCases,
                accountUseCases = authenticatedUseCases.accountUseCases,
                roleUseCases = authenticatedUseCases.roleUseCases,
                buildingUserUseCases = authenticatedUseCases.buildingUserUseCases,
                equipmentUserUseCases = authenticatedUseCases.equipmentUserUseCases,
                authenticationUseCases = authenticatedUseCases.authenticationUseCases
            )
        }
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
        val store = store {
            UserListScreenStore(
                state = UserListScreenState(),
                router = router,
                userUseCases = authenticatedUseCases.userUseCases,
                accountUseCases = authenticatedUseCases.accountUseCases,
                roleUseCases = authenticatedUseCases.roleUseCases,
                buildingUserUseCases = authenticatedUseCases.buildingUserUseCases,
                equipmentUserUseCases = authenticatedUseCases.equipmentUserUseCases,
                authenticationUseCases = authenticatedUseCases.authenticationUseCases
            )
        }

        store.send(action = UserListScreenAction.SelectUser(userUuid = userUuid))

        store.stateFlow.first { router.backStack.lastOrNull() is Screen.UserDetail }
        assertEquals(expected = listOf(Screen.UserList, Screen.UserDetail(uuid = userUuid)), actual = router.backStack.toList())
    }

    /** Verifies that selecting an account opens its account screen in place of the screens on top of the list, and reports its user as the selected user. */
    @Test
    fun selectAccountNavigatesToTheAccountScreen() = runUnitTest {
        val authenticatedUseCases = dependency.get()
            .getUserDependency(account = FakeData.adminAccount)
            .useCases
        val userUuid = uuid().toString()
        router.navigate(screen = Screen.UserList)
        router.navigate(screen = Screen.UserDetail(uuid = uuid().toString()))
        val store = store {
            UserListScreenStore(
                state = UserListScreenState(),
                router = router,
                userUseCases = authenticatedUseCases.userUseCases,
                accountUseCases = authenticatedUseCases.accountUseCases,
                roleUseCases = authenticatedUseCases.roleUseCases,
                buildingUserUseCases = authenticatedUseCases.buildingUserUseCases,
                equipmentUserUseCases = authenticatedUseCases.equipmentUserUseCases,
                authenticationUseCases = authenticatedUseCases.authenticationUseCases
            )
        }

        store.send(action = UserListScreenAction.SelectAccount(userUuid = userUuid))

        val state = store.stateFlow.first { it.openUserUuid == userUuid }
        assertEquals(expected = listOf(Screen.UserList, Screen.Account(uuid = userUuid)), actual = router.backStack.toList())
        assertEquals(expected = userUuid, actual = state.selectedUserUuid)
    }

    /** Verifies that a user with an account is listed with it. */
    @Test
    fun accountsAreListedWithTheirUsers() = runUnitTest {
        val useCases = dependency.get()
            .getUserDependency(account = FakeData.adminAccount)
            .useCases
        useCases.authenticationUseCases.login(credentials = FakeData.adminCredentials)
        useCases.accountUseCases.createAccount(registrationForm = FakeData.registrationForm)
        AppFile.userPreferences.save { userFilterDefaults }
        router.navigate(screen = Screen.UserList)

        val store = store {
            UserListScreenStore(
                state = UserListScreenState(),
                router = router,
                userUseCases = useCases.userUseCases,
                accountUseCases = useCases.accountUseCases,
                roleUseCases = useCases.roleUseCases,
                buildingUserUseCases = useCases.buildingUserUseCases,
                equipmentUserUseCases = useCases.equipmentUserUseCases,
                authenticationUseCases = useCases.authenticationUseCases
            )
        }
        val state = store.stateFlow.first { state -> state.users.any { it.user.uuid == FakeData.user.uuid && it.account != null } }

        assertEquals(expected = true, actual = state.users.first { it.user.uuid == FakeData.user.uuid }.account)
    }

    /** Verifies that only the visible properties are reported, ignoring unknown names, while the listed users stay whole. */
    @Test
    fun visiblePropertiesAreReported() = runUnitTest {
        val useCases = dependency.get()
            .getUserDependency(account = FakeData.adminAccount)
            .useCases
        useCases.authenticationUseCases.login(credentials = FakeData.adminCredentials)
        useCases.userUseCases.upsertUser(user = FakeData.user)
        AppFile.userPreferences.save { userFilterDefaults.copy(visibleProperties = listOf("UNKNOWN", Property.UUID.name, Property.ACCOUNT.name)) }
        router.navigate(screen = Screen.UserList)

        val store = store {
            UserListScreenStore(
                state = UserListScreenState(),
                router = router,
                userUseCases = useCases.userUseCases,
                accountUseCases = useCases.accountUseCases,
                roleUseCases = useCases.roleUseCases,
                buildingUserUseCases = useCases.buildingUserUseCases,
                equipmentUserUseCases = useCases.equipmentUserUseCases,
                authenticationUseCases = useCases.authenticationUseCases
            )
        }
        val state = store.stateFlow.first { state -> state.visibleProperties.isNotEmpty() && state.users.any { it.user.uuid == FakeData.user.uuid } }

        assertEquals(expected = setOf(Property.UUID, Property.ACCOUNT), actual = state.visibleProperties)
        assertEquals(expected = FakeData.user.name, actual = state.users.first { it.user.uuid == FakeData.user.uuid }.user.name)
    }
}
