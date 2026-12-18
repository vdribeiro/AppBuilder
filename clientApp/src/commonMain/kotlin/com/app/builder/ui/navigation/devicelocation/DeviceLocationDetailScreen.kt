package com.app.builder.ui.navigation.devicelocation

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.tooling.preview.PreviewLightDark
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.app.builder.core.locale.now
import com.app.builder.core.security.uuid
import com.app.builder.domain.EntityType
import com.app.builder.domain.devicelocation.DeviceLocation
import com.app.builder.ui.InjectTranslations
import com.app.builder.ui.LocalSplitScreen
import com.app.builder.ui.Preview
import com.app.builder.ui.component.actionbar.ActionBar
import com.app.builder.ui.component.filters.FiltersAction
import com.app.builder.ui.component.filters.FiltersState
import com.app.builder.ui.component.navigation.Navigation
import com.app.builder.ui.component.navigation.NavigationRoute
import com.app.builder.ui.feature.account.SessionState
import com.app.builder.ui.feature.devicelocation.DeviceLocationCard
import com.app.builder.ui.feature.devicelocation.DeviceLocationItem
import com.app.builder.ui.navigation.LocalRouter
import com.app.builder.ui.screen.Screen
import com.app.builder.ui.store.Store
import com.app.builder.ui.store.previewStore
import com.app.builder.ui.uri.openMap

/**
 * The user-facing Device Location Detail Screen, showing a single device location, which can be deleted and restored.
 *
 * @param sessionStore The session store shared by every screen.
 * @param filtersStore The device location filters shared by every device location screen, shown when the device location list is beside this screen.
 * @param store Provides the device location detail state and receives its actions.
 */
@Composable
fun DeviceLocationDetailScreen(
    sessionStore: Store<SessionState, Unit>,
    filtersStore: Store<FiltersState, FiltersAction>,
    store: Store<DeviceLocationDetailScreenState, DeviceLocationDetailScreenAction>,
) {
    val state by store.stateFlow.collectAsStateWithLifecycle()
    val deviceLocation = state.item?.deviceLocation
    val deleted = deviceLocation?.deletedAt != null

    val router = LocalRouter.current
    val splitScreen = LocalSplitScreen.current
    val uriHandler = LocalUriHandler.current

    Screen(
        onBackClick = { router.back() },
        topBar = {
            ActionBar(
                sessionStore = sessionStore,
                filtersStore = filtersStore.takeIf { splitScreen },
                entityType = EntityType.DEVICE_LOCATION,
                ownerUuid = state.item?.deviceLocation?.userUuid,
                deleted = deleted,
                onDeleteClick = if (deviceLocation != null) {
                    { store.send(action = if (it) DeviceLocationDetailScreenAction.Delete else DeviceLocationDetailScreenAction.Restore) }
                } else null,
            )
        },
        bottomBar = { Navigation(sessionStore = sessionStore, selected = NavigationRoute.DEVICE_LOCATION) },
    ) {
        Column(modifier = Modifier.fillMaxSize().verticalScroll(state = rememberScrollState())) {
            DeviceLocationCard(
                item = state.item,
                onShowMapClick = deviceLocation?.let {
                    { uriHandler.openMap(latitude = it.latitude, longitude = it.longitude, address = null) }
                },
            )
        }
    }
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
        store = previewStore(
            initialState = DeviceLocationDetailScreenState(
                item = DeviceLocationItem(deviceLocation = deviceLocation, userName = "Vitor Ribeiro")
            )
        )
    )
}
