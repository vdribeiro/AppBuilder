package com.app.builder.ui.navigation.devicelocation

import kotlinx.collections.immutable.persistentMapOf
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.PreviewLightDark
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.app.builder.core.locale.now
import com.app.builder.core.locale.toInstant
import com.app.builder.core.security.uuid
import com.app.builder.domain.DeviceLocation
import com.app.builder.domain.EntityType
import com.app.builder.domain.User
import com.app.builder.ui.InjectTranslations
import com.app.builder.ui.LocalSplitScreen
import com.app.builder.ui.Preview
import com.app.builder.ui.component.actionbar.ActionBar
import com.app.builder.ui.component.card.DeviceLocationCard
import com.app.builder.ui.component.devicelocation.rounded
import com.app.builder.ui.component.filters.FiltersAction
import com.app.builder.ui.component.filters.FiltersState
import com.app.builder.ui.component.link.LinkPickerAction
import com.app.builder.ui.component.link.LinkPickerState
import com.app.builder.ui.component.list.UserItem
import com.app.builder.ui.component.navigation.Navigation
import com.app.builder.ui.component.navigation.NavigationRoute
import com.app.builder.ui.component.session.SessionState
import com.app.builder.ui.component.user.UserLinkPicker
import com.app.builder.ui.navigation.LocalRouter
import com.app.builder.ui.screen.Screen
import com.app.builder.ui.store.Store
import com.app.builder.ui.store.previewStore

/**
 * The user-facing Device Location Detail Screen, showing a single device location and editing its user, device time and coordinates.
 *
 * @param sessionStore The session store shared by every screen.
 * @param filtersStore The device location filters shared by every device location screen, shown when the device location list is beside this screen.
 * @param userFiltersStore The user list filters, shown in the user picker.
 * @param userPickerStore Provides the user picker state and receives its actions.
 * @param store Provides the device location detail state and receives its actions.
 */
@Composable
fun DeviceLocationDetailScreen(
    sessionStore: Store<SessionState, Unit>,
    filtersStore: Store<FiltersState, FiltersAction>,
    userFiltersStore: Store<FiltersState, FiltersAction>,
    userPickerStore: Store<LinkPickerState<User, UserItem>, LinkPickerAction>,
    store: Store<DeviceLocationDetailScreenState, DeviceLocationDetailScreenAction>,
) {
    val state by store.stateFlow.collectAsStateWithLifecycle()
    val deviceLocation = state.deviceLocation
    val deleted = deviceLocation?.deletedAt != null

    val router = LocalRouter.current
    val splitScreen = LocalSplitScreen.current

    Screen(
        onBackClick = { router.back() },
        topBar = {
            ActionBar(
                sessionStore = sessionStore,
                filtersStore = filtersStore.takeIf { splitScreen },
                entityType = EntityType.DEVICE_LOCATION,
                deleted = deleted,
                onEditClick = if (deviceLocation != null && !state.editing && !deleted) {
                    { store.send(action = DeviceLocationDetailScreenAction.Edit) }
                } else null,
                onSaveClick = if (state.editing) {
                    { store.send(action = DeviceLocationDetailScreenAction.Save) }
                } else null,
                onCancelClick = if (state.editing) {
                    { store.send(action = DeviceLocationDetailScreenAction.Cancel) }
                } else null,
                onDeleteClick = if (deviceLocation != null && !state.editing) {
                    { store.send(action = if (it) DeviceLocationDetailScreenAction.Delete else DeviceLocationDetailScreenAction.Restore) }
                } else null,
            )
        },
        bottomBar = { Navigation(sessionStore = sessionStore, selected = NavigationRoute.DEVICE_LOCATION) },
    ) {
        Column(modifier = Modifier.fillMaxSize().verticalScroll(state = rememberScrollState())) {
            DeviceLocationCard(
                enabled = deviceLocation != null && state.editing,
                uuid = deviceLocation?.uuid?.toString(),
                modifiedAt = deviceLocation?.modifiedAt?.toString(),
                deletedAt = deviceLocation?.deletedAt?.toString(),
                userUuid = deviceLocation?.userUuid?.toString(),
                userName = deviceLocation?.let { state.userNames[it.userUuid] },
                onUserClick = deviceLocation?.let {
                    { userPickerStore.send(action = LinkPickerAction.Open(picked = setOf(element = it.userUuid))) }
                },
                provider = deviceLocation?.provider,
                fixTime = deviceLocation?.fixTime?.toString(),
                deviceTime = deviceLocation?.deviceTime?.toString(),
                onDeviceTimeChange = { utc -> utc.toInstant()?.let { store.send(action = DeviceLocationDetailScreenAction.ChangeDeviceTime(deviceTime = it)) } },
                latitude = state.latitude.takeIf { deviceLocation != null },
                onLatitudeChange = { store.send(action = DeviceLocationDetailScreenAction.ChangeLatitude(latitude = it)) },
                latitudeError = state.latitudeError,
                longitude = state.longitude.takeIf { deviceLocation != null },
                onLongitudeChange = { store.send(action = DeviceLocationDetailScreenAction.ChangeLongitude(longitude = it)) },
                longitudeError = state.longitudeError,
                altitude = deviceLocation?.altitude?.rounded(),
                accuracy = deviceLocation?.accuracy?.rounded(),
                bearing = deviceLocation?.bearing?.rounded(),
                speed = deviceLocation?.speed?.rounded(),
            )
        }
    }

    UserLinkPicker(
        store = userPickerStore,
        filtersStore = userFiltersStore,
        title = "device_location_pick_user",
        onConfirm = { users -> users.firstOrNull()?.let { store.send(action = DeviceLocationDetailScreenAction.ChangeUser(userUuid = it.uuid)) } }
    )
}

@PreviewLightDark
@Composable
private fun DeviceLocationDetailScreenPreview() = Preview {
    InjectTranslations(
        translations = mapOf(
            "device_location_user_name" to "User Name",
            "device_location_device_time" to "Device time",
            "device_location_fix_time" to "Fix time",
            "device_location_latitude" to "Latitude",
            "device_location_longitude" to "Longitude",
            "device_location_accuracy" to "Accuracy",
            "device_location_provider" to "Provider"
        )
    )
    val deviceLocation = DeviceLocation(
        uuid = uuid(),
        userUuid = uuid(),
        provider = "gps",
        fixTime = now(),
        deviceTime = now(),
        latitude = 38.7223,
        longitude = -9.1393,
        altitude = null,
        accuracy = 5.0,
        bearing = null,
        speed = null,
    )
    DeviceLocationDetailScreen(
        sessionStore = previewStore(initialState = SessionState()),
        filtersStore = previewStore(initialState = FiltersState()),
        userFiltersStore = previewStore(initialState = FiltersState()),
        userPickerStore = previewStore(initialState = LinkPickerState()),
        store = previewStore(
            initialState = DeviceLocationDetailScreenState(
                deviceLocation = deviceLocation,
                latitude = deviceLocation.latitude.toString(),
                longitude = deviceLocation.longitude.toString(),
                userNames = persistentMapOf(deviceLocation.userUuid to "Vitor Ribeiro")
            )
        )
    )
}
