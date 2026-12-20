package com.app.builder.ui.feature.registry

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlinx.coroutines.flow.first
import com.app.builder.Dependency.getUserDependency
import com.app.builder.core.config.ClientFlags
import com.app.builder.core.locale.now
import com.app.builder.core.security.uuid
import com.app.builder.domain.gateway.registry.toRegistrySchema
import com.app.builder.test.FakeData
import com.app.builder.test.TestCase

class RegistryUserLinkPickerTest: TestCase() {

    override suspend fun beforeTest() {
        super.beforeTest()
        ClientFlags.set { it.copy(http = true, registries = true) }
    }

    /** Verifies that the picker lists only the users that are not deleted and are the user of a registry. */
    @Test
    fun pickerListsUsersWithRegistries() = runUnitTest {
        val graph = dependency.get()
        val useCases = graph.getUserDependency(account = FakeData.adminAccount).useCases
        useCases.authenticationUseCases.login(credentials = FakeData.adminCredentials)
        val registered = FakeData.user.copy(uuid = uuid(), name = "Jane Registered")
        val without = FakeData.user.copy(uuid = uuid(), name = "Jane Without")
        val deleted = FakeData.user.copy(uuid = uuid(), name = "Jane Gone", deletedAt = now())
        listOf(registered, without, deleted).forEach { useCases.userUseCases.upsertUser(user = it) }
        listOf(registered, deleted).forEach { user ->
            graph.database.registryQueries.upsertRegistry(Registry = FakeData.registry.copy(requestUuid = uuid(), userUuid = user.uuid).toRegistrySchema())
        }
        val store = store { registryUserLinkPickerStore(userUseCases = useCases.userUseCases, registryUseCases = useCases.registryUseCases) }

        val state = store.stateFlow.first { state -> state.candidates.any { it.uuid == registered.uuid } }

        assertEquals(expected = listOf(element = registered.uuid), actual = state.candidates.map { it.uuid })
    }
}
