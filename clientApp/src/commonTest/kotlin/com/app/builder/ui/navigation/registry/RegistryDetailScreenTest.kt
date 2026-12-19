package com.app.builder.ui.navigation.registry

import kotlin.test.Test
import kotlin.test.assertNull
import kotlin.test.assertTrue
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.app.builder.Dependency.getUserDependency
import com.app.builder.core.config.ClientFlags
import com.app.builder.core.security.uuid
import com.app.builder.domain.gateway.UseCases
import com.app.builder.domain.gateway.registry.toRegistrySchema
import com.app.builder.domain.registry.Registry
import com.app.builder.test.FakeData
import com.app.builder.test.TestCase
import com.app.builder.ui.component.filters.FiltersState
import com.app.builder.ui.component.filters.FiltersStore
import com.app.builder.ui.feature.account.SessionState
import com.app.builder.ui.feature.account.SessionStore

class RegistryDetailScreenTest: TestCase() {

    override suspend fun beforeTest() {
        super.beforeTest()
        ClientFlags.set { it.copy(http = true, scheduler = true, registries = true) }
    }

    /**
     * Logs the admin user in and stores [registry], when there is one.
     *
     * @param registry The registry to store, or `null` to store none.
     * @return The use cases of the admin user.
     */
    private suspend fun loggedInUseCases(registry: Registry? = null): UseCases {
        val useCases = dependency.get()
            .getUserDependency(account = FakeData.adminAccount)
            .useCases
        useCases.authenticationUseCases.login(credentials = FakeData.adminCredentials)
        if (registry != null) dependency.get().database.registryQueries.upsertRegistry(Registry = registry.toRegistrySchema())
        return useCases
    }

    /**
     * Renders the registry detail screen of the registry with [registryUuid], as the registry entry provider does.
     *
     * @param useCases The use cases backing the stores.
     * @param registryUuid Request UUID of the registry the screen shows.
     * @return The [RegistryDetailScreenStore] and the [SessionStore] rendered.
     */
    private fun ComposeUiTest.setRegistryDetailScreen(useCases: UseCases, registryUuid: String): Pair<RegistryDetailScreenStore, SessionStore> {
        val store = store {
            RegistryDetailScreenStore(
                state = RegistryDetailScreenState(),
                registryUseCases = useCases.registryUseCases,
                registryUuid = registryUuid
            )
        }
        val sessionStore = store { SessionStore(state = SessionState(), authenticationUseCases = useCases.authenticationUseCases) }
        val filtersStore = store { FiltersStore(state = FiltersState()) }

        setUI {
            RegistryDetailScreen(
                sessionStore = sessionStore,
                filtersStore = filtersStore,
                store = store,
            )
        }

        return store to sessionStore
    }

    /** Verifies that the registry detail screen displays the request and its device in its main fields, the indented payload once its section is expanded and the UUIDs once the metadata is expanded, without any add, edit, save or delete action. */
    @Test
    fun registryDetailScreen() = runUITest {
        val useCases = loggedInUseCases(registry = FakeData.registry)
        val [store, sessionStore] = setRegistryDetailScreen(useCases = useCases, registryUuid = FakeData.registry.requestUuid.toString())

        assertTrue(actual = router.backStack.isEmpty())
        waitUntil { store.state.item?.userName != null && sessionStore.state.account != null }

        onNodeWithTag(testTag = "action_bar").assertIsDisplayed()
        onNodeWithTag(testTag = "navigation_bar").assertIsDisplayed()
        listOf("action_add", "action_edit", "action_save", "action_delete").forEach { onNodeWithTag(testTag = it).assertDoesNotExist() }

        onNodeWithText(text = "registry_request_type").assertIsDisplayed()
        onNodeWithText(text = "registry_request_type_post").assertIsDisplayed()
        listOf(
            "registry_entity_type",
            "registry_item",
            "registry_user_name",
            "registry_request_utc",
            "registry_request_sent_utc",
            "registry_device",
            "registry_app_version",
        ).forEach { onNodeWithText(text = it).assertExists() }
        listOf("registry_entity_type_user", FakeData.user.name, FakeData.adminUser.name).forEach { onNodeWithText(text = it).assertExists() }
        listOf("registry_payload", "section_metadata").forEach { onNodeWithTag(testTag = it).assertExists() }

        val payload = requireNotNull(value = store.state.item?.payload)
        assertTrue(actual = payload.contains(other = "\n"))
        onNodeWithText(text = payload).assertDoesNotExist()
        onNodeWithTag(testTag = "registry_payload_expand").performScrollTo().performClick()
        onNodeWithText(text = payload).performScrollTo().assertIsDisplayed()

        val uuids = listOf(FakeData.user.uuid, FakeData.registry.requestUuid, FakeData.adminUser.uuid, FakeData.registry.deviceUuid).map { it.toString() }
        uuids.forEach { onNodeWithText(text = it).assertDoesNotExist() }
        onNodeWithTag(testTag = "section_metadata_expand").performScrollTo().performClick()
        uuids.forEach { onNodeWithText(text = it).assertExists() }
    }

    /** Verifies that the properties and the sections without a value are left out of the card. */
    @Test
    fun propertiesWithoutAValueAreLeftOut() = runUITest {
        val registry = FakeData.registry.copy(requestUuid = uuid(), entityUuid = null, entityType = null, payload = null)
        val useCases = loggedInUseCases(registry = registry)
        val [store, sessionStore] = setRegistryDetailScreen(useCases = useCases, registryUuid = registry.requestUuid.toString())

        waitUntil { store.state.item?.userName != null && sessionStore.state.account != null }

        onNodeWithText(text = "registry_request_type").assertIsDisplayed()
        listOf("registry_entity_type", "registry_item").forEach { onNodeWithText(text = it).assertDoesNotExist() }
        onNodeWithTag(testTag = "registry_payload").assertDoesNotExist()
        onNodeWithTag(testTag = "section_metadata_expand").performScrollTo().performClick()
        onNodeWithText(text = registry.requestUuid.toString()).assertExists()
        onNodeWithText(text = "registry_entity_uuid").assertDoesNotExist()
    }

    /** Verifies that the screen shows its bars and no registry property while the item is `null`. */
    @Test
    fun nothingIsShownWhileTheItemIsNull() = runUITest {
        val useCases = loggedInUseCases()
        val [store, sessionStore] = setRegistryDetailScreen(useCases = useCases, registryUuid = uuid().toString())

        waitUntil { sessionStore.state.account != null }
        waitForIdle()

        assertNull(actual = store.state.item)
        onNodeWithTag(testTag = "action_bar").assertIsDisplayed()
        onNodeWithTag(testTag = "navigation_bar").assertIsDisplayed()
        listOf("registry_request_type", "registry_request_uuid", "registry_payload").forEach { onNodeWithText(text = it).assertDoesNotExist() }
    }
}
