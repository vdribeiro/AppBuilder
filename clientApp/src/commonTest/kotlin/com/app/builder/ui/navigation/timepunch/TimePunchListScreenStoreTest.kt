package com.app.builder.ui.navigation.timepunch

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.time.Instant
import kotlinx.coroutines.flow.first
import com.app.builder.Dependency.getUserDependency
import com.app.builder.core.config.ClientFlags
import com.app.builder.core.devicelocation.DeviceLocation
import com.app.builder.core.security.uuid
import com.app.builder.data.storage.AppFile
import com.app.builder.data.storage.file.ActionBarFile
import com.app.builder.domain.gateway.UseCases
import com.app.builder.domain.timepunch.TimePunch
import com.app.builder.domain.timepunch.TimePunch.Property
import com.app.builder.test.FakeData
import com.app.builder.test.TestCase
import com.app.builder.ui.navigation.Screen

class TimePunchListScreenStoreTest: TestCase() {

    override suspend fun beforeTest() {
        super.beforeTest()
        ClientFlags.set { it.copy(http = true, scheduler = true) }
    }

    /** A manual time punch of the admin user, in 2020. */
    private val early = TimePunch(
        userUuid = FakeData.adminUser.uuid,
        time = Instant.parse(input = "2020-01-01T09:00:00Z"),
    )

    /** An NFC time punch of the admin user, in 2021. */
    private val late = TimePunch(
        userUuid = FakeData.adminUser.uuid,
        time = Instant.parse(input = "2021-06-01T18:00:00Z"),
        source = TimePunch.Source.NFC,
    )

    /** A deleted time punch of the admin user, which the list only shows on request. */
    private val deleted = TimePunch(
        userUuid = FakeData.adminUser.uuid,
        time = Instant.parse(input = "2019-01-01T09:00:00Z"),
        deletedAt = Instant.parse(input = "2021-01-01T00:00:00Z"),
    )

    /** Every [Property] name, so every property is searchable and visible unless a test narrows it. */
    private val allProperties = Property.entries.map { it.name }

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
     * @param useCases The use cases the store reads and writes with.
     * @param lastKnownLocation The last known location of this device, or `null` when there is none.
     * @return The time punch list store.
     */
    private fun store(useCases: UseCases, lastKnownLocation: DeviceLocation? = null): TimePunchListScreenStore = store {
        TimePunchListScreenStore(
            state = TimePunchListScreenState(),
            router = router,
            timePunchUseCases = useCases.timePunchUseCases,
            deviceLocationUseCases = useCases.deviceLocationUseCases,
            userUseCases = useCases.userUseCases,
            authenticationUseCases = useCases.authenticationUseCases,
            lastKnownLocation = { lastKnownLocation }
        )
    }

    /** Verifies that the list sorts by time, hides the deleted time punches and shows the user name and source of each one. */
    @Test
    fun listsTimePunchesNewestFirst() = runUnitTest {
        val useCases = loggedInUseCases()
        listOf(early, late, deleted).forEach { useCases.timePunchUseCases.upsertTimePunch(timePunch = it) }
        AppFile.timePunchPreferences.save {
            ActionBarFile.Data(sortProperty = Property.TIME.name, sortAscending = false, searchableProperties = allProperties, visibleProperties = allProperties)
        }

        val items = store(useCases = useCases).stateFlow.first { state -> state.timePunches.size == 2 && state.timePunches.all { it.userName != null } }.timePunches

        assertEquals(expected = listOf(late.uuid, early.uuid), actual = items.map { it.timePunch.uuid })
        assertEquals(expected = listOf(late.userUuid, early.userUuid), actual = items.map { it.timePunch.userUuid })
        assertEquals(expected = listOf(TimePunch.Source.NFC, TimePunch.Source.MANUAL), actual = items.map { it.timePunch.source })
        assertEquals(expected = listOf(FakeData.adminUser.name, FakeData.adminUser.name), actual = items.map { it.userName })
    }

    /** Verifies that only the visible properties are reported, ignoring unknown names, while the listed time punches stay whole. */
    @Test
    fun visiblePropertiesAreReported() = runUnitTest {
        val useCases = loggedInUseCases()
        useCases.timePunchUseCases.upsertTimePunch(timePunch = early)
        AppFile.timePunchPreferences.save {
            ActionBarFile.Data(sortProperty = Property.TIME.name, searchableProperties = allProperties, visibleProperties = listOf("UNKNOWN", Property.TIME.name, Property.SOURCE.name))
        }

        val state = store(useCases = useCases).stateFlow.first { state -> state.timePunches.size == 1 && state.timePunches.all { it.userName != null } }

        assertEquals(expected = setOf(Property.TIME, Property.SOURCE), actual = state.visibleProperties)
        assertEquals(expected = early.userUuid, actual = state.timePunches.single().timePunch.userUuid)
        assertEquals(expected = FakeData.adminUser.name, actual = state.timePunches.single().userName)
    }

    /** Verifies that punching the clock creates a manual time punch for the current user. */
    @Test
    fun punchCreatesATimePunchForTheCurrentUser() = runUnitTest {
        val useCases = loggedInUseCases()
        val store = store(useCases = useCases)
        store.stateFlow.first { it.userUuid != null }

        store.send(action = TimePunchListScreenAction.Punch)

        val created = useCases.timePunchUseCases.observeTimePunches().first { it.isNotEmpty() }.single()
        assertEquals(expected = FakeData.adminUser.uuid, actual = created.userUuid)
        assertEquals(expected = TimePunch.Source.MANUAL, actual = created.source)
        assertNull(actual = created.deviceLocationUuid)
    }

    /** Verifies that punching the clock stores the last known location of this device for the current user, linked to the punch. */
    @Test
    fun punchStoresTheLastKnownLocation() = runUnitTest {
        val useCases = loggedInUseCases()
        val fix = DeviceLocation(
            uuid = uuid(),
            provider = "gps",
            fixTime = 1_600_000_000_000,
            deviceTime = 1_600_000_001_000,
            latitude = 38.7223,
            longitude = -9.1393,
            altitude = null,
            accuracy = 5.0,
            bearing = null,
            speed = null,
        )

        val store = store(useCases = useCases, lastKnownLocation = fix)
        store.stateFlow.first { it.userUuid != null }

        store.send(action = TimePunchListScreenAction.Punch)

        val recorded = useCases.deviceLocationUseCases.observeDeviceLocations().first { it.isNotEmpty() }.single()
        val created = useCases.timePunchUseCases.observeTimePunches().first { it.isNotEmpty() }.single()
        assertEquals(expected = fix.uuid, actual = recorded.uuid)
        assertEquals(expected = FakeData.adminUser.uuid, actual = recorded.userUuid)
        assertEquals(expected = fix.latitude to fix.longitude, actual = recorded.latitude to recorded.longitude)
        assertEquals(expected = fix.uuid, actual = created.deviceLocationUuid)
    }

    /** Verifies that the time punch of the detail screen in the back stack is reported as the selected time punch. */
    @Test
    fun selectedTimePunchIsReported() = runUnitTest {
        val useCases = loggedInUseCases()
        router.navigate(screen = Screen.TimePunchList)
        router.navigate(screen = Screen.TimePunchDetail(uuid = early.uuid.toString()))

        val state = store(useCases = useCases).stateFlow.first { it.selectedTimePunchUuid != null }

        assertEquals(expected = early.uuid.toString(), actual = state.openTimePunchUuid)
        assertEquals(expected = early.uuid.toString(), actual = state.selectedTimePunchUuid)
    }

    /** Verifies that punching the clock reports the created time punch as the selected time punch. */
    @Test
    fun punchSelectsTheCreatedTimePunch() = runUnitTest {
        val useCases = loggedInUseCases()
        val store = store(useCases = useCases)
        store.stateFlow.first { it.userUuid != null }

        store.send(action = TimePunchListScreenAction.Punch)

        val created = useCases.timePunchUseCases.observeTimePunches().first { it.isNotEmpty() }.single()
        val state = store.stateFlow.first { it.selectedTimePunchUuid != null }
        assertEquals(expected = created.uuid.toString(), actual = state.selectedTimePunchUuid)
    }
}
