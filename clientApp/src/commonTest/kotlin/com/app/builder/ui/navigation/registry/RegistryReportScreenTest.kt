package com.app.builder.ui.navigation.registry

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Duration.Companion.hours
import kotlin.time.Instant
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onNodeWithTag
import com.app.builder.Dependency.getUserDependency
import com.app.builder.core.config.ClientFlags
import com.app.builder.core.security.uuid
import com.app.builder.data.serializer.encode
import com.app.builder.domain.EntityType
import com.app.builder.domain.gateway.UseCases
import com.app.builder.domain.gateway.registry.toRegistrySchema
import com.app.builder.domain.registry.Registry
import com.app.builder.test.FakeData
import com.app.builder.test.TestCase
import com.app.builder.ui.component.filters.FiltersState
import com.app.builder.ui.component.filters.FiltersStore
import com.app.builder.ui.feature.account.SessionState
import com.app.builder.ui.feature.account.SessionStore
import com.app.builder.ui.feature.registry.RegistryReportKind
import com.app.builder.ui.feature.registry.registryUserLinkPickerStore
import com.app.builder.ui.navigation.Screen

class RegistryReportScreenTest: TestCase() {

    override suspend fun beforeTest() {
        super.beforeTest()
        ClientFlags.set { it.copy(http = true, scheduler = true, registryReports = true, registries = true) }
    }

    /** The start of the reported range. */
    private val from = Instant.parse(input = "2020-01-01T00:00:00Z")

    /** The end of the reported range. */
    private val to = Instant.parse(input = "2020-01-08T00:00:00Z")

    /** The registries of the admin user: a tag login away from its place, a saved task, and a password login. */
    private val registries = listOf(
        registry(hour = 3, payload = "tag_login_out_of_place"),
        registry(hour = 2, payload = encode(value = FakeData.task), entityType = EntityType.TASK),
        registry(hour = 1, payload = "login"),
    )

    /**
     * Builds a registry of a request of the admin user made an hour times [hour] into the range.
     *
     * @param hour The hours between the start of the range and the request.
     * @param payload The payload of the request.
     * @param entityType The type of the entity of the request.
     * @return The registry.
     */
    private fun registry(hour: Int, payload: String?, entityType: EntityType = EntityType.ACCOUNT): Registry = FakeData.registry.copy(
        requestUuid = uuid(),
        requestUtc = from + hour.hours,
        requestSentUtc = from + hour.hours,
        userUuid = FakeData.adminUser.uuid,
        entityUuid = FakeData.adminUser.uuid,
        entityType = entityType,
        payload = payload
    )

    /**
     * Logs the admin in, stores [registries] and renders the registry report screen over the range between [from] and [to].
     *
     * @return The [RegistryReportScreenStore] rendered.
     */
    private suspend fun ComposeUiTest.setRegistryReportScreen(): RegistryReportScreenStore {
        val graph = dependency.get()
        val useCases: UseCases = graph.getUserDependency(account = FakeData.adminAccount).useCases
        useCases.authenticationUseCases.login(credentials = FakeData.adminCredentials)
        registries.forEach { graph.database.registryQueries.upsertRegistry(Registry = it.toRegistrySchema()) }

        val store = store {
            RegistryReportScreenStore(
                state = RegistryReportScreenState(from = from, to = to),
                router = router,
                registryUseCases = useCases.registryUseCases,
                userUseCases = useCases.userUseCases,
                authenticationUseCases = useCases.authenticationUseCases
            )
        }
        val sessionStore = store { SessionStore(state = SessionState(), authenticationUseCases = useCases.authenticationUseCases) }
        val filtersStore = store { FiltersStore(state = FiltersState()) }
        val userFiltersStore = store { FiltersStore(state = FiltersState()) }
        val userPickerStore = store { registryUserLinkPickerStore(userUseCases = useCases.userUseCases, registryUseCases = useCases.registryUseCases, single = true) }

        setUI {
            RegistryReportScreen(
                sessionStore = sessionStore,
                filtersStore = filtersStore,
                userFiltersStore = userFiltersStore,
                userPickerStore = userPickerStore,
                store = store,
            )
        }
        return store
    }

    /** Verifies that the report is for the current user at first, counts its logins and tag warnings, tells its last activity, lists its saved task and the events of its account newest first, noting the first registry of its device, warns on the tag login away from its place, and that an item opens its registry. */
    @Test
    fun registryReport() = runUITest {
        val store = setRegistryReportScreen()

        waitUntil { store.state.items.any { it.title == "report_registry_event_tag_login_out_of_place" } }
        assertEquals(expected = FakeData.adminUser.uuid, actual = store.state.userUuid)
        assertEquals(expected = store.state.items.sortedByDescending { it.time }, actual = store.state.items)

        val warned = store.state.items.first { it.title == "report_registry_event_tag_login_out_of_place" }
        assertEquals(expected = "report_registry_tag_warning", actual = warned.warning)
        val saved = store.state.items.single { it.subject == "registry_entity_type_task" }
        assertEquals(expected = "registry_request_type_post", actual = saved.title)
        assertEquals(expected = RegistryReportKind.SAVED, actual = saved.kind)
        assertEquals(expected = RegistryReportKind.LOGIN, actual = warned.kind)
        assertEquals(expected = true, actual = saved.text?.startsWith(prefix = FakeData.task.title))
        assertEquals(expected = 1, actual = store.state.items.count { it.title == "report_registry_event_password_login" })
        assertEquals(expected = listOf("report_registry_new_device"), actual = store.state.items.mapNotNull { it.note })
        assertEquals(expected = "report_registry_new_device", actual = store.state.items.last().note)

        assertEquals(expected = 2, actual = store.state.logins)
        assertEquals(expected = 1, actual = store.state.tagWarnings)
        assertEquals(expected = registries.first().requestUtc, actual = store.state.lastActivity)
        onNodeWithTag(testTag = "registry_report").assertIsDisplayed()
        onNodeWithTag(testTag = "registry_report_logins").assertIsDisplayed()
        store.send(action = RegistryReportScreenAction.SelectRegistry(registryUuid = warned.registryUuid.orEmpty()))
        waitUntil { router.backStack.lastOrNull() == Screen.RegistryDetail(uuid = registries.first().requestUuid.toString()) }
    }
}
