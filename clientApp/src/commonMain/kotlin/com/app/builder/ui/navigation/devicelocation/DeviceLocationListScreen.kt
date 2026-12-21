package com.app.builder.ui.navigation.devicelocation

import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableSet
import kotlinx.coroutines.launch
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AddLocationAlt
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.tooling.preview.PreviewLightDark
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.app.builder.core.locale.now
import com.app.builder.core.security.uuid
import com.app.builder.domain.devicelocation.DeviceLocation
import com.app.builder.ui.Preview
import com.app.builder.ui.component.actionbar.ActionBar
import com.app.builder.ui.component.filters.FiltersAction
import com.app.builder.ui.component.filters.FiltersState
import com.app.builder.ui.component.navigation.Navigation
import com.app.builder.ui.component.navigation.NavigationRoute
import com.app.builder.ui.core.button.Fab
import com.app.builder.ui.core.button.FloatingActionButtonPadding
import com.app.builder.ui.core.image.Icon
import com.app.builder.ui.core.overlay.Snackbar
import com.app.builder.ui.core.overlay.Tooltip
import com.app.builder.ui.devicelocation.LocalDeviceLocationProvider
import com.app.builder.ui.feature.account.SessionState
import com.app.builder.ui.feature.devicelocation.DeviceLocationItem
import com.app.builder.ui.feature.devicelocation.DeviceLocationList
import com.app.builder.ui.getTranslation
import com.app.builder.ui.navigation.LocalRouter
import com.app.builder.ui.navigation.authenticatedScreen
import com.app.builder.ui.permission.LocalPermissionManager
import com.app.builder.ui.permission.Permission
import com.app.builder.ui.screen.Screen
import com.app.builder.ui.store.Store
import com.app.builder.ui.store.previewStore

/**
 * The user-facing Device Location List Screen, showing the list of device locations and, to a signed-in user on a device with a location provider, the floating button to record the location of this device.
 * A denied location permission and a missing location show in a snackbar.
 *
 * @param sessionStore The session store shared by every screen.
 * @param filtersStore The device location filters shared by every device location screen.
 * @param store Provides the device location list state and receives its actions.
 */
@Composable
fun DeviceLocationListScreen(
    sessionStore: Store<SessionState, Unit>,
    filtersStore: Store<FiltersState, FiltersAction>,
    store: Store<DeviceLocationListScreenState, DeviceLocationListScreenAction>
) {
    val state by store.stateFlow.collectAsStateWithLifecycle()

    val router = LocalRouter.current
    val permissionManager = LocalPermissionManager.current
    val deviceLocationProvider = LocalDeviceLocationProvider.current
    val coroutineScope = rememberCoroutineScope()
    val recordable = state.userUuid != null && state.recordable && deviceLocationProvider.available

    LaunchedEffect(Unit) { store.send(action = DeviceLocationListScreenAction.SyncDeviceLocations) }

    Screen(
        onBackClick = { router.back(fallback = authenticatedScreen) },
        topBar = { ActionBar(sessionStore = sessionStore, filtersStore = filtersStore) },
        bottomBar = { Navigation(sessionStore = sessionStore, selected = NavigationRoute.DEVICE_LOCATION) },
        floatingActionButton = if (recordable) {
            {
                Tooltip(text = getTranslation(key = "device_location_record")) {
                    Fab(
                        modifier = Modifier.testTag(tag = "device_location_record"),
                        onClick = {
                            coroutineScope.launch {
                                val granted = permissionManager.grantPermission(permission = Permission.LOCATION)
                                store.send(action = if (granted) DeviceLocationListScreenAction.Punch else DeviceLocationListScreenAction.LocationPermissionDenied)
                            }
                        },
                        content = { Icon(imageVector = Icons.Default.AddLocationAlt, contentDescription = getTranslation(key = "device_location_record")) }
                    )
                }
            }
        } else null,
        snackbarHost = {
            state.message?.let {
                Snackbar(message = getTranslation(key = it), onDismiss = { store.send(action = DeviceLocationListScreenAction.DismissMessage) })
            }
        }
    ) {
        DeviceLocationList(
            items = state.deviceLocations,
            visibleProperties = state.visibleProperties,
            selectedUuid = state.openDeviceLocationUuid,
            scrollToUuid = state.selectedDeviceLocationUuid,
            contentPadding = if (recordable) FloatingActionButtonPadding else PaddingValues(),
            onClick = { store.send(action = DeviceLocationListScreenAction.SelectDeviceLocation(deviceLocationUuid = it.deviceLocation.uuid.toString())) }
        )
    }
}

@PreviewLightDark
@Composable
private fun DeviceLocationListScreenPreview() = Preview {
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
    DeviceLocationListScreen(
        sessionStore = previewStore(initialState = SessionState()),
        filtersStore = previewStore(initialState = FiltersState()),
        store = previewStore(
            initialState = DeviceLocationListScreenState(
                deviceLocations = persistentListOf(DeviceLocationItem(deviceLocation = deviceLocation, userName = "Vitor Ribeiro")),
                visibleProperties = DeviceLocation.Property.entries.toImmutableSet(),
                userUuid = uuid()
            )
        )
    )
}
