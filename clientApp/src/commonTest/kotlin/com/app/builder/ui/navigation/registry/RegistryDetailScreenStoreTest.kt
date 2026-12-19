package com.app.builder.ui.navigation.registry

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlinx.coroutines.flow.first
import com.app.builder.Dependency.getUserDependency
import com.app.builder.core.config.ClientFlags
import com.app.builder.core.security.uuid
import com.app.builder.domain.gateway.UseCases
import com.app.builder.domain.gateway.authentication.toUserSchema
import com.app.builder.domain.gateway.registry.toRegistrySchema
import com.app.builder.domain.permission.PermissionType
import com.app.builder.domain.registry.Registry
import com.app.builder.test.FakeData
import com.app.builder.test.TestCase

class RegistryDetailScreenStoreTest: TestCase() {

    override suspend fun beforeTest() {
        super.beforeTest()
        ClientFlags.set { it.copy(http = true, scheduler = true) }
    }

    /**
     * Logs the admin user in and stores [registry].
     *
     * @param registry The registry to store.
     * @return The use cases of the admin user.
     */
    private suspend fun storedRegistryUseCases(registry: Registry = FakeData.registry): UseCases {
        val useCases = dependency.get()
            .getUserDependency(account = FakeData.adminAccount)
            .useCases
        useCases.authenticationUseCases.login(credentials = FakeData.adminCredentials)
        dependency.get().database.registryQueries.upsertRegistry(Registry = registry.toRegistrySchema())
        return useCases
    }

    /**
     * Creates the store of the given [useCases].
     *
     * @param useCases The use cases the store reads with.
     * @param registryUuid Request UUID of the registry the store shows.
     * @return The registry detail store.
     */
    private fun store(useCases: UseCases, registryUuid: String = FakeData.registry.requestUuid.toString()): RegistryDetailScreenStore = store {
        RegistryDetailScreenStore(
            state = RegistryDetailScreenState(),
            registryUseCases = useCases.registryUseCases,
            registryUuid = registryUuid
        )
    }

    /** Verifies that an invalid UUID leaves the state empty. */
    @Test
    fun invalidUuidLeavesTheStateEmpty() = runUnitTest {
        val store = store(useCases = storedRegistryUseCases(), registryUuid = "not-a-uuid")
        testScheduler.advanceUntilIdle()

        assertEquals(expected = RegistryDetailScreenState(), actual = store.state)
    }

    /** Verifies that an unknown UUID gives a `null` item. */
    @Test
    fun unknownUuidGivesNoItem() = runUnitTest {
        val store = store(useCases = storedRegistryUseCases(), registryUuid = uuid().toString())
        testScheduler.advanceUntilIdle()

        assertNull(actual = store.state.item)
    }

    /** Verifies that the store shows the stored registry as an item, with the name of its user, the name of its entity and its request type. */
    @Test
    fun showsTheStoredRegistry() = runUnitTest {
        val state = store(useCases = storedRegistryUseCases()).stateFlow.first { it.item?.userName != null }

        assertEquals(expected = FakeData.registry, actual = state.item?.registry)
        assertEquals(expected = FakeData.adminUser.name, actual = state.item?.userName)
        assertEquals(expected = FakeData.user.name, actual = state.item?.itemName)
        assertEquals(expected = "registry_request_type_post", actual = state.item?.actionKey)
    }

    /** Verifies that the item has no user name when the account cannot read the user of the registry, even when that user is stored. */
    @Test
    fun userNameIsMissingWhenTheUserIsNotReadable() = runUnitTest {
        val useCases = dependency.get()
            .getUserDependency(account = FakeData.adminAccount.copy(permissions = FakeData.adminAccount.permissions - PermissionType.USER))
            .useCases
        val registry = FakeData.registry.copy(requestUuid = uuid(), userUuid = FakeData.user.uuid)
        val database = dependency.get().database
        database.registryQueries.upsertRegistry(Registry = registry.toRegistrySchema())
        database.userQueries.upsertUser(User = FakeData.user.toUserSchema())

        val state = store(useCases = useCases, registryUuid = registry.requestUuid.toString()).stateFlow.first { it.item != null }

        assertEquals(expected = registry.requestUuid, actual = state.item?.registry?.requestUuid)
        assertNull(actual = state.item?.userName)
    }

    /** Verifies that a JSON payload is shown over several indented lines, while the registry keeps the payload as stored. */
    @Test
    fun jsonPayloadIsIndented() = runUnitTest {
        val registry = FakeData.registry.copy(requestUuid = uuid(), payload = "{\"name\":\"Boiler\"}")

        val state = store(useCases = storedRegistryUseCases(registry = registry), registryUuid = registry.requestUuid.toString()).stateFlow.first { it.item != null }

        assertEquals(expected = "{\n    \"name\": \"Boiler\"\n}", actual = state.item?.payload)
        assertEquals(expected = registry.payload, actual = state.item?.registry?.payload)
    }

    /** Verifies that a registry without a payload is shown without one. */
    @Test
    fun missingPayloadIsShownAsMissing() = runUnitTest {
        val registry = FakeData.registry.copy(requestUuid = uuid(), payload = null)

        val state = store(useCases = storedRegistryUseCases(registry = registry), registryUuid = registry.requestUuid.toString()).stateFlow.first { it.item != null }

        assertNull(actual = state.item?.payload)
        assertNull(actual = state.item?.itemName)
        assertEquals(expected = "registry_request_type_post", actual = state.item?.actionKey)
    }

    /** Verifies that a `POST` whose payload has a `deletedAt` value is shown as a `DELETE`, while the registry keeps its request type. */
    @Test
    fun postWithDeletedAtIsShownAsDelete() = runUnitTest {
        val registry = FakeData.registry.copy(requestUuid = uuid(), requestType = "POST", payload = "{\"name\":\"Boiler\",\"deletedAt\":\"2026-11-09T10:00:00Z\"}")

        val state = store(useCases = storedRegistryUseCases(registry = registry), registryUuid = registry.requestUuid.toString()).stateFlow.first { it.item != null }

        assertEquals(expected = "registry_request_type_delete", actual = state.item?.actionKey)
        assertEquals(expected = "POST", actual = state.item?.registry?.requestType)
        assertEquals(expected = "Boiler", actual = state.item?.itemName)
    }
}
