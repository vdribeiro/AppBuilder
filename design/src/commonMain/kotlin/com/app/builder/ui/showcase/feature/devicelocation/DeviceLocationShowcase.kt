package com.app.builder.ui.showcase.feature.devicelocation

import kotlin.time.Instant
import kotlinx.collections.immutable.persistentListOf
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.PreviewLightDark
import androidx.compose.ui.unit.dp
import com.app.builder.core.security.uuid
import com.app.builder.domain.devicelocation.DeviceLocation
import com.app.builder.ui.Preview
import com.app.builder.ui.feature.devicelocation.DeviceLocationCard
import com.app.builder.ui.feature.devicelocation.DeviceLocationItem
import com.app.builder.ui.feature.devicelocation.DeviceLocationList
import com.app.builder.ui.showcase.ShowcaseSection

/** Displays the device location list and the device location card. */
@Composable
fun DeviceLocationShowcase() {
    Column(
        modifier = Modifier.padding(all = 16.dp),
        verticalArrangement = Arrangement.spacedBy(space = 32.dp),
    ) {
        ShowcaseSection(title = "Device location list") { DeviceLocationListPreview() }
        ShowcaseSection(title = "Device location card") { DeviceLocationCardPreview() }
    }
}

/** Displays a device location list with every property visible, where tapping a row selects it. */
@Composable
private fun DeviceLocationListPreview() {
    val items = rememberDeviceLocationItems()
    var selectedUuid by remember { mutableStateOf<String?>(value = null) }
    DeviceLocationList(
        modifier = Modifier.height(height = 240.dp),
        items = items,
        selectedUuid = selectedUuid,
        onClick = { selectedUuid = it.deviceLocation.uuid.toString() }
    )
}

/** Displays a device location card with every property and a button that shows the device location on a map. */
@Composable
private fun DeviceLocationCardPreview() {
    val items = rememberDeviceLocationItems()
    DeviceLocationCard(
        item = items.first(),
        onShowMapClick = {}
    )
}

/**
 * Remembers sample device locations: a GPS fix with every property, a network fix without the optional properties, and a deleted fix of another user.
 *
 * @return The sample device location items.
 */
@Composable
private fun rememberDeviceLocationItems() = remember {
    val userUuid = uuid()
    persistentListOf(
        DeviceLocationItem(
            deviceLocation = DeviceLocation(
                uuid = uuid(),
                modifiedAt = Instant.parse(input = "2026-11-09T09:00:05Z"),
                userUuid = userUuid,
                provider = "gps",
                fixTime = Instant.parse(input = "2026-11-09T09:00:00Z"),
                deviceTime = Instant.parse(input = "2026-11-09T09:00:01Z"),
                latitude = 38.7223,
                longitude = -9.1393,
                altitude = 112.4,
                accuracy = 4.8,
                bearing = 87.25,
                speed = 1.36,
            ),
            userName = "Vitor Ribeiro"
        ),
        DeviceLocationItem(
            deviceLocation = DeviceLocation(
                uuid = uuid(),
                modifiedAt = Instant.parse(input = "2026-11-09T18:00:05Z"),
                userUuid = userUuid,
                provider = "network",
                fixTime = Instant.parse(input = "2026-11-09T18:00:00Z"),
                deviceTime = Instant.parse(input = "2026-11-09T18:00:00Z"),
                latitude = 38.7369,
                longitude = -9.1427,
                altitude = null,
                accuracy = 25.0,
                bearing = null,
                speed = null,
            ),
            userName = "Vitor Ribeiro"
        ),
        DeviceLocationItem(
            deviceLocation = DeviceLocation(
                uuid = uuid(),
                modifiedAt = Instant.parse(input = "2026-11-10T10:00:00Z"),
                deletedAt = Instant.parse(input = "2026-11-10T10:00:00Z"),
                userUuid = uuid(),
                provider = "fused",
                fixTime = Instant.parse(input = "2026-11-10T09:00:00Z"),
                deviceTime = Instant.parse(input = "2026-11-10T09:00:00Z"),
                latitude = 41.1579,
                longitude = -8.6291,
                altitude = null,
                accuracy = 12.0,
                bearing = null,
                speed = null,
            ),
            userName = "Jane Doe"
        ),
    )
}

/** Previews the device location showcase in light and dark themes. */
@PreviewLightDark
@Composable
private fun DeviceLocationShowcasePreview() = Preview {
    DeviceLocationShowcase()
}
