package com.app.builder.ui.feature.devicelocation

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlinx.coroutines.flow.first
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import com.app.builder.Dependency.getUserDependency
import com.app.builder.core.config.ClientFlags
import com.app.builder.core.locale.getLocalDateTime
import com.app.builder.core.locale.now
import com.app.builder.core.security.uuid
import com.app.builder.test.FakeData
import com.app.builder.test.TestCase
import com.app.builder.ui.component.filters.FiltersAction
import com.app.builder.ui.component.filters.FiltersState
import com.app.builder.ui.component.link.Link
import com.app.builder.ui.component.link.LinkPickerAction
import com.app.builder.ui.store.Store

class DeviceLocationLinkPickerTest: TestCase() {

    override suspend fun beforeTest() {
        super.beforeTest()
        ClientFlags.set { it.copy(http = true, scheduler = true) }
    }

    /** Verifies that the picker leaves out the deleted device locations, names each user and keeps the picked device locations. */
    @Test
    fun pickerLeavesOutDeletedDeviceLocations() = runUnitTest {
        val useCases = dependency.get()
            .getUserDependency(account = FakeData.adminAccount)
            .useCases
        useCases.authenticationUseCases.login(credentials = FakeData.adminCredentials)
        val deviceLocation = FakeData.deviceLocation.copy(userUuid = FakeData.adminUser.uuid)
        val deleted = deviceLocation.copy(uuid = uuid(), deletedAt = now())
        listOf(deviceLocation, deleted).forEach { useCases.deviceLocationUseCases.upsertDeviceLocation(deviceLocation = it) }
        val store = store {
            deviceLocationLinkPickerStore(
                deviceLocationUseCases = useCases.deviceLocationUseCases,
                userUseCases = useCases.userUseCases,
                authenticationUseCases = useCases.authenticationUseCases
            )
        }

        val state = store.stateFlow.first { it.items.size == 1 && it.items.all { item -> item.userName != null } }
        assertEquals(expected = listOf(element = deviceLocation.uuid), actual = state.items.map { it.deviceLocation.uuid })
        assertEquals(expected = listOf<String?>(FakeData.adminUser.name), actual = state.items.map { it.userName })

        store.send(action = LinkPickerAction.Open(picked = setOf(deviceLocation.uuid)))
        assertEquals(expected = setOf(element = deviceLocation.uuid), actual = store.state.picked)
    }

    /** Verifies that saving the picker confirms the ticked device locations as links named by their user and localized device time. */
    @Test
    fun pickerConfirmsTickedDeviceLocationsAsLinks() = runUITest {
        val useCases = dependency.get()
            .getUserDependency(account = FakeData.adminAccount)
            .useCases
        useCases.authenticationUseCases.login(credentials = FakeData.adminCredentials)
        val deviceLocation = FakeData.deviceLocation.copy(userUuid = FakeData.adminUser.uuid)
        useCases.deviceLocationUseCases.upsertDeviceLocation(deviceLocation = deviceLocation)
        val store = store {
            deviceLocationLinkPickerStore(
                deviceLocationUseCases = useCases.deviceLocationUseCases,
                userUseCases = useCases.userUseCases,
                authenticationUseCases = useCases.authenticationUseCases,
                single = true
            )
        }
        var confirmed: List<Link>? = null

        setUI {
            DeviceLocationLinkPicker(
                store = store,
                filtersStore = Store<FiltersState, FiltersAction>(initialState = FiltersState(filtersExpanded = true)),
                title = "nfc_pick_entity",
                onConfirm = { confirmed = it }
            )
        }
        waitUntil { store.state.items.singleOrNull()?.userName != null }
        store.send(action = LinkPickerAction.Open(picked = emptySet()))
        waitForIdle()
        onNodeWithTag(testTag = "device_location_row_0").performClick()
        waitUntil { store.state.picked.toSet() == setOf(element = deviceLocation.uuid) }
        onNode(matcher = hasTestTag(testTag = "action_save") and hasAnyAncestor(matcher = hasTestTag(testTag = "device_location_picker"))).performClick()
        waitUntil { confirmed != null }

        val link = assertNotNull(actual = confirmed).single()
        assertEquals(expected = deviceLocation.uuid, actual = link.uuid)
        assertEquals(expected = "${FakeData.adminUser.name} · ${getLocalDateTime(utc = deviceLocation.deviceTime.toString())}", actual = link.name)
    }
}
