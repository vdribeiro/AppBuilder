package com.app.builder.ui.navigation.registry

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlinx.coroutines.flow.first
import com.app.builder.Dependency.getUserDependency
import com.app.builder.core.config.ClientFlags
import com.app.builder.core.security.uuid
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

        val store = store { RegistryListScreenStore(state = RegistryListScreenState(), router = router, registryUseCases = authenticatedUseCases.registryUseCases) }
        val state = store.stateFlow.first { it.selectedRegistryUuid != null }

        assertEquals(expected = registryUuid, actual = state.selectedRegistryUuid)
    }
}
