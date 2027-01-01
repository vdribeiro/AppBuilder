package com.app.builder.ui.navigation.registry

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.collections.immutable.toPersistentList
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.app.builder.Dependency.getUserDependency
import com.app.builder.core.config.ClientFlags
import com.app.builder.core.security.uuid
import com.app.builder.data.storage.AppFile
import com.app.builder.data.storage.file.ActionBarFile
import com.app.builder.domain.authentication.UserCredentials
import com.app.builder.domain.gateway.UseCases
import com.app.builder.domain.gateway.registry.toRegistrySchema
import com.app.builder.domain.registry.Registry
import com.app.builder.domain.account.Account
import com.app.builder.domain.permission.PermissionAction
import com.app.builder.domain.permission.PermissionScope
import com.app.builder.domain.permission.PermissionType
import com.app.builder.test.FakeData
import com.app.builder.test.TestCase
import com.app.builder.test.count
import com.app.builder.ui.component.filters.FiltersState
import com.app.builder.ui.component.filters.FiltersStore
import com.app.builder.ui.feature.account.SessionState
import com.app.builder.ui.feature.account.SessionStore
import com.app.builder.ui.navigation.Router
import com.app.builder.ui.navigation.Screen

class RegistryListScreenTest: TestCase() {

    override suspend fun beforeTest() {
        super.beforeTest()
        ClientFlags.set { it.copy(http = true, scheduler = true, registries = true) }
    }

    /**
     * Logs in with [credentials] and stores [registries].
     *
     * @param credentials The credentials to log in with.
     * @param registries The registries to store.
     * @param account The account of the user logged in.
     * @return The use cases of the user logged in.
     */
    private suspend fun loggedInUseCases(
        credentials: UserCredentials = FakeData.adminCredentials,
        registries: List<Registry>,
        account: Account = if (credentials == FakeData.adminCredentials) FakeData.adminAccount else FakeData.account
    ): UseCases {
        mockServer.logins = mockServer.logins + (credentials to (if (credentials == FakeData.adminCredentials) FakeData.adminAuthentication else FakeData.authentication).copy(account = account))
        val useCases = dependency.get()
            .getUserDependency(account = account)
            .useCases
        useCases.authenticationUseCases.login(credentials = credentials)
        registries.forEach { dependency.get().database.registryQueries.upsertRegistry(Registry = it.toRegistrySchema()) }
        return useCases
    }

    /**
     * Renders the registry list screen with its filters store, which seeds the preferences the list store waits for, as the registry entry provider does.
     *
     * @param useCases The use cases backing the stores.
     * @return The [RegistryListScreenStore], the [SessionStore] and the [FiltersStore] rendered.
     */
    private fun ComposeUiTest.setRegistryListScreen(useCases: UseCases): Triple<RegistryListScreenStore, SessionStore, FiltersStore> {
        val properties = Registry.Property.entries.map { it.name }.toPersistentList()
        val defaults = ActionBarFile.Data(
            search = "",
            sortProperty = Registry.Property.REQUEST_UTC.name,
            sortAscending = false,
            visibleProperties = properties,
            searchableProperties = properties,
        )
        val sessionStore = store { SessionStore(state = SessionState(), authenticationUseCases = useCases.authenticationUseCases) }
        val filtersStore = store {
            FiltersStore(
                state = FiltersState(visibleProperties = properties, searchableProperties = properties),
                actionBarFile = AppFile.registryPreferences,
                defaults = defaults
            )
        }
        val store = store { RegistryListScreenStore(state = RegistryListScreenState(), router = router, registryUseCases = useCases.registryUseCases, authenticationUseCases = useCases.authenticationUseCases) }

        setUI {
            RegistryListScreen(
                sessionStore = sessionStore,
                filtersStore = filtersStore,
                store = store
            )
        }

        return Triple(first = store, second = sessionStore, third = filtersStore)
    }

    /** Verifies that the registry list displays a stored registry and its count, without an add action, and that tapping its row navigates to its detail screen. */
    @Test
    fun registryScreen() = runUITest {
        val useCases = loggedInUseCases(registries = listOf(FakeData.registry))
        val [store, sessionStore, filtersStore] = setRegistryListScreen(useCases = useCases)

        assertTrue(actual = router.backStack.isEmpty())
        waitUntil { store.state.registries.size == 1 && sessionStore.state.account != null }

        onNodeWithTag(testTag = "action_bar").assertIsDisplayed()
        onNodeWithTag(testTag = "navigation_bar").assertIsDisplayed()
        onNodeWithText(text = "navigation_registry").assertIsSelected()
        onNodeWithTag(testTag = "action_add").assertDoesNotExist()

        onNodeWithTag(testTag = "registry_list").assertIsDisplayed()
        onNodeWithTag(testTag = "registry_list").count(count = 1)

        waitUntil { filtersStore.state.count == 1 }
        if (!filtersStore.state.filtersExpanded) onNodeWithTag(testTag = "action_expand").performClick()
        onNodeWithTag(testTag = "action_count").assertTextEquals("1")

        onNodeWithTag(testTag = "registry_row_0").assertIsDisplayed().performClick()
        val registryDetailScreen = Screen.RegistryDetail(uuid = FakeData.registry.requestUuid.toString())
        assertEquals(expected = listOf(registryDetailScreen), actual = router.backStack.toList())
        waitUntil { store.state.openRegistryUuid == store.state.registries.first().registry.requestUuid.toString() }
    }

    /** Verifies that the selected registry follows the registry detail screen in the backstack, however it got there. */
    @Test
    fun selectionFollowsDetailScreen() = runUITest {
        val otherRegistry = FakeData.registry.copy(requestUuid = uuid())
        val useCases = loggedInUseCases(registries = listOf(FakeData.registry, otherRegistry))
        val [store, _, _] = setRegistryListScreen(useCases = useCases)

        waitUntil { store.state.registries.size == 2 }
        fun selectedUuids() = store.state.let { state -> state.registries.map { it.registry.requestUuid.toString() }.filter { it == state.openRegistryUuid } }

        router.navigate(screen = Screen.RegistryList)
        router.navigate(screen = Screen.RegistryDetail(uuid = otherRegistry.requestUuid.toString()), option = Router.NavOption.REPLACE_LAST)
        waitForIdle()
        waitUntil { selectedUuids() == listOf(otherRegistry.requestUuid.toString()) }

        router.navigate(screen = Screen.RegistryDetail(uuid = FakeData.registry.requestUuid.toString()), option = Router.NavOption.REPLACE_LAST)
        waitForIdle()
        waitUntil { selectedUuids() == listOf(FakeData.registry.requestUuid.toString()) }
        router.back()
        waitForIdle()
        waitUntil { selectedUuids().isEmpty() }
    }

    /** Verifies that a user granted to read its own registries lists its own registries alone. */
    @Test
    fun ownRegistries() = runUITest {
        // FakeData.registry belongs to the admin user.
        val ownRegistry = FakeData.registry.copy(requestUuid = uuid(), userUuid = FakeData.user.uuid)
        val account = FakeData.account.copy(permissions = mapOf(PermissionType.REGISTRY to mapOf(PermissionAction.READ to PermissionScope.MINE)))
        val useCases = loggedInUseCases(credentials = FakeData.credentials, registries = listOf(FakeData.registry, ownRegistry), account = account)
        val [store, _, _] = setRegistryListScreen(useCases = useCases)

        waitUntil { store.state.registries.size == 1 }
        onNodeWithTag(testTag = "registry_row_0").assertIsDisplayed()
        assertEquals(expected = listOf(ownRegistry.requestUuid.toString()), actual = store.state.registries.map { it.registry.requestUuid.toString() })
    }
}
