package com.app.builder.ui.navigation.registry

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.uuid.Uuid
import kotlinx.coroutines.flow.first
import com.app.builder.Dependency.getUserDependency
import com.app.builder.core.config.ClientFlags
import com.app.builder.core.security.uuid
import com.app.builder.data.storage.AppFile
import com.app.builder.data.storage.file.ActionBarFile
import com.app.builder.domain.gateway.UseCases
import com.app.builder.domain.gateway.registry.toRegistrySchema
import com.app.builder.domain.registry.Registry.Property
import com.app.builder.test.FakeData
import com.app.builder.test.TestCase
import com.app.builder.ui.navigation.Screen

class RegistryListScreenStoreTest: TestCase() {

    override suspend fun beforeTest() {
        super.beforeTest()
        ClientFlags.set { it.copy(http = true, scheduler = true) }
    }

    /** Verifies that the registry of the detail screen in the back stack is reported as the selected registry. */
    @Test
    fun selectedRegistryIsReported() = runUnitTest {
        val authenticatedUseCases = dependency.get()
            .getUserDependency(account = FakeData.adminAccount)
            .useCases
        val registryUuid = uuid().toString()
        router.navigate(screen = Screen.RegistryList)
        router.navigate(screen = Screen.RegistryDetail(uuid = registryUuid))

        val store = store { RegistryListScreenStore(state = RegistryListScreenState(), router = router, registryUseCases = authenticatedUseCases.registryUseCases, authenticationUseCases = authenticatedUseCases.authenticationUseCases) }
        val state = store.stateFlow.first { it.selectedRegistryUuid != null }

        assertEquals(expected = registryUuid, actual = state.selectedRegistryUuid)
    }

    /**
     * Logs the admin user in.
     *
     * @return The use cases of the admin user.
     */
    private suspend fun loggedInUseCases(): UseCases {
        val useCases = dependency.get()
            .getUserDependency(account = FakeData.adminAccount)
            .useCases
        useCases.authenticationUseCases.login(credentials = FakeData.adminCredentials)
        return useCases
    }

    /**
     * Creates the store of the given [useCases].
     *
     * @param useCases The use cases the store reads with.
     * @return The registry list store.
     */
    private fun store(useCases: UseCases): RegistryListScreenStore = store {
        RegistryListScreenStore(state = RegistryListScreenState(), router = router, registryUseCases = useCases.registryUseCases, authenticationUseCases = useCases.authenticationUseCases)
    }

    /** Verifies that selecting a registry opens its detail screen on top of the list. */
    @Test
    fun selectRegistryNavigatesToTheDetailScreen() = runUnitTest {
        val store = store(useCases = loggedInUseCases())
        val registryUuid = uuid().toString()
        router.navigate(screen = Screen.RegistryList)

        store.send(action = RegistryListScreenAction.SelectRegistry(registryUuid = registryUuid))

        store.stateFlow.first { router.backStack.lastOrNull() is Screen.RegistryDetail }
        assertEquals(expected = listOf(Screen.RegistryList, Screen.RegistryDetail(uuid = registryUuid)), actual = router.backStack.toList())
    }

    /** Verifies that the list keeps the registries whose request UUID contains the search, skipping an unknown searchable property. */
    @Test
    fun searchesByRequestUuid() = runUnitTest {
        val useCases = loggedInUseCases()
        val other = FakeData.registry.copy(requestUuid = Uuid.random())
        listOf(FakeData.registry, other).forEach { dependency.get().database.registryQueries.upsertRegistry(Registry = it.toRegistrySchema()) }
        AppFile.registryPreferences.save {
            ActionBarFile.Data(
                search = other.requestUuid.toString().uppercase(),
                searchableProperties = listOf("UNKNOWN", Property.REQUEST_UUID.name),
                sortProperty = Property.REQUEST_UUID.name,
            )
        }

        val store = store(useCases = useCases)
        val registries = store.stateFlow.first { state -> state.registries.isNotEmpty() }.registries

        assertEquals(expected = listOf(other.requestUuid), actual = registries.map { it.registry.requestUuid })
    }
}
