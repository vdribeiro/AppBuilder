package com.app.builder.ui.feature.devicelocation

import kotlin.time.Instant
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.persistentSetOf
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.tooling.preview.PreviewLightDark
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.app.builder.core.locale.getLocalDateTime
import com.app.builder.core.security.uuid
import com.app.builder.data.storage.AppFile
import com.app.builder.domain.devicelocation.DeviceLocation
import com.app.builder.domain.gateway.authentication.AuthenticationUseCases
import com.app.builder.domain.gateway.devicelocation.DeviceLocationUseCases
import com.app.builder.domain.gateway.user.UserUseCases
import com.app.builder.ui.InjectTranslations
import com.app.builder.ui.Preview
import com.app.builder.ui.component.filters.FiltersAction
import com.app.builder.ui.component.filters.FiltersState
import com.app.builder.ui.component.link.Link
import com.app.builder.ui.component.link.LinkPicker
import com.app.builder.ui.component.link.LinkPickerAction
import com.app.builder.ui.component.link.LinkPickerState
import com.app.builder.ui.component.link.LinkPickerStore
import com.app.builder.ui.store.Store
import com.app.builder.ui.store.previewStore

/**
 * Creates the store of a device location picker, picking from every device location that is not deleted, with the device location list filters.
 *
 * @param deviceLocationUseCases Use cases used to observe every device location.
 * @param userUseCases Use cases used to observe the users of the devices.
 * @param authenticationUseCases Use cases used to observe the current user.
 * @param single Whether at most one device location is ticked.
 * @return The device location picker store.
 */
internal fun deviceLocationLinkPickerStore(
    deviceLocationUseCases: DeviceLocationUseCases,
    userUseCases: UserUseCases,
    authenticationUseCases: AuthenticationUseCases,
    single: Boolean = false
): LinkPickerStore<NamedDeviceLocation, DeviceLocationItem> = LinkPickerStore(
    state = LinkPickerState(filters = deviceLocationFilterDefaults),
    candidates = combine(
        flow = deviceLocationUseCases.observeDeviceLocations(),
        flow2 = userUseCases.observeUsers(),
        flow3 = authenticationUseCases.observeCurrentUser()
    ) { deviceLocations, users, currentUser ->
        deviceLocations.filter { it.deletedAt == null }.named(users = users, currentUser = currentUser)
    },
    filters = flow { emitAll(flow = AppFile.deviceLocationPreferences.cache().map { it ?: deviceLocationFilterDefaults }) },
    uuid = { it.deviceLocation.uuid },
    single = single,
    toItems = { candidates, filters, _ ->
        candidates.filtered(actionBarData = filters.copy(showMine = false, showDeleted = false)).map { DeviceLocationItem(deviceLocation = it.deviceLocation, userName = it.userName) }
    }
)

/**
 * A dialog to tick the device locations to link, shown while the picker is open.
 *
 * @param store Provides the device location picker state and receives its actions.
 * @param filtersStore The device location list filters.
 * @param title The title of the dialog, translated.
 * @param onConfirm Callback for when the dialog is saved, with the ticked device locations as links named by their user and localized device time.
 */
@Composable
fun DeviceLocationLinkPicker(
    store: Store<LinkPickerState<NamedDeviceLocation, DeviceLocationItem>, LinkPickerAction>,
    filtersStore: Store<FiltersState, FiltersAction>,
    title: String = "",
    onConfirm: (ImmutableList<Link>) -> Unit = {},
) {
    val state by store.stateFlow.collectAsStateWithLifecycle()
    val visibleProperties = remember(state.filters.visibleProperties) { state.filters.visibleProperties.toDeviceLocationProperties() }

    LinkPicker(
        modifier = Modifier.testTag(tag = "device_location_picker"),
        store = store,
        filtersStore = filtersStore,
        title = title,
        onConfirm = { deviceLocations ->
            onConfirm(
                deviceLocations.map {
                    Link(
                        uuid = it.deviceLocation.uuid,
                        name = listOfNotNull(it.userName, getLocalDateTime(utc = it.deviceLocation.deviceTime.toString())).joinToString(separator = " · ")
                    )
                }.toImmutableList()
            )
        },
    ) { items, onClick ->
        DeviceLocationList(items = items, visibleProperties = visibleProperties, checkedUuids = state.picked, onClick = { onClick(it.deviceLocation.uuid.toString()) })
    }
}

@PreviewLightDark
@Composable
private fun DeviceLocationLinkPickerPreview() = Preview {
    InjectTranslations(translations = mapOf("nfc_pick_entity" to "Pick an item"))
    val picked = DeviceLocation(
        uuid = uuid(),
        userUuid = uuid(),
        provider = "gps",
        fixTime = Instant.parse(input = "2026-11-09T09:00:00Z"),
        deviceTime = Instant.parse(input = "2026-11-09T09:00:00Z"),
        latitude = 38.7223,
        longitude = -9.1393,
        altitude = null,
        accuracy = 5.0,
        bearing = null,
        speed = null
    )
    DeviceLocationLinkPicker(
        store = previewStore(
            initialState = LinkPickerState(
                open = true,
                picked = persistentSetOf(picked.uuid),
                filters = deviceLocationFilterDefaults,
                items = persistentListOf(DeviceLocationItem(deviceLocation = picked, userName = "Vitor Ribeiro")),
            )
        ),
        filtersStore = previewStore(initialState = FiltersState()),
        title = "nfc_pick_entity",
    )
}
