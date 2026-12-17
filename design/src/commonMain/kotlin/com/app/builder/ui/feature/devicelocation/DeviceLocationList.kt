package com.app.builder.ui.feature.devicelocation

import kotlin.uuid.Uuid
import kotlin.time.Instant
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.ImmutableSet
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.persistentSetOf
import kotlinx.collections.immutable.toImmutableSet
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.tooling.preview.PreviewLightDark
import androidx.compose.ui.unit.dp
import com.app.builder.core.security.uuid
import com.app.builder.domain.devicelocation.DeviceLocation
import com.app.builder.domain.devicelocation.DeviceLocation.Property
import com.app.builder.ui.Preview
import com.app.builder.ui.component.list.EntityRow
import com.app.builder.ui.component.list.ScrollToItem
import com.app.builder.ui.core.image.Icon
import com.app.builder.ui.core.list.LazyColumn
import com.app.builder.ui.getDateTime

/**
 * Device location list, showing on each row only the properties in [visibleProperties].
 *
 * @param modifier The [Modifier] to be applied to the root layout.
 * @param items An [ImmutableList] of [DeviceLocationItem]s.
 * @param visibleProperties The device location properties shown on each row.
 * @param selectedUuid UUID of the device location that is currently open, shown as selected, or `null` for none.
 * @param checkedUuids UUIDs of the device locations ticked in a picker, or `null` outside a picker, where rows have no checkbox.
 * @param scrollToUuid UUID of the item the list scrolls to when it is not fully visible, or `null` for none.
 * @param contentPadding The padding around the rows, scrolled along with them.
 * @param onClick A callback invoked when an item is selected by the user.
 */
@Composable
fun DeviceLocationList(
    modifier: Modifier = Modifier,
    items: ImmutableList<DeviceLocationItem> = persistentListOf(),
    visibleProperties: ImmutableSet<Property> = Property.entries.toImmutableSet(),
    selectedUuid: String? = null,
    checkedUuids: ImmutableSet<Uuid>? = null,
    scrollToUuid: String? = null,
    contentPadding: PaddingValues = PaddingValues(all = 0.dp),
    onClick: (DeviceLocationItem) -> Unit = {}
) {
    val state = rememberLazyListState()
    ScrollToItem(state = state, items = items, key = scrollToUuid) { it.deviceLocation.uuid.toString() }

    LazyColumn(
        modifier = modifier
            .testTag(tag = "device_location_list")
            .fillMaxSize(),
        state = state,
        contentPadding = contentPadding,
        horizontalAlignment = Alignment.Start,
    ) {
        itemsIndexed(items = items, key = { _, item -> item.deviceLocation.uuid.toString() }) { index, item ->
            val deviceLocation = item.deviceLocation
            val uuid = deviceLocation.uuid.toString()
            EntityRow(
                modifier = Modifier
                    .testTag(tag = "device_location_row_$index")
                    .clickable { onClick(item) },
                selected = uuid == selectedUuid,
                deleted = deviceLocation.deletedAt != null,
                checked = checkedUuids?.contains(element = deviceLocation.uuid),
                headline = deviceLocation.deviceTime.takeIf { Property.DEVICE_TIME in visibleProperties }?.let { getDateTime(utc = it.toString()) },
                supporting = listOfNotNull(
                    item.userName.takeIf { Property.USER_NAME in visibleProperties },
                    listOfNotNull(
                        deviceLocation.latitude.takeIf { Property.LATITUDE in visibleProperties }?.toString(),
                        deviceLocation.longitude.takeIf { Property.LONGITUDE in visibleProperties }?.toString(),
                    ).takeIf { it.isNotEmpty() }?.joinToString(separator = ", "),
                    listOfNotNull(
                        deviceLocation.provider.takeIf { Property.PROVIDER in visibleProperties },
                        deviceLocation.accuracy.takeIf { Property.ACCURACY in visibleProperties }?.let { "±${it.rounded()} m" },
                        deviceLocation.altitude?.takeIf { Property.ALTITUDE in visibleProperties }?.let { "${it.rounded()} m" },
                        deviceLocation.bearing?.takeIf { Property.BEARING in visibleProperties }?.let { "${it.rounded()}°" },
                        deviceLocation.speed?.takeIf { Property.SPEED in visibleProperties }?.let { "${it.rounded()} m/s" },
                    ).takeIf { it.isNotEmpty() }?.joinToString(separator = " · "),
                ).takeIf { it.isNotEmpty() }?.joinToString(separator = "\n"),
                metadata = listOf(
                    uuid.takeIf { Property.UUID in visibleProperties },
                    deviceLocation.userUuid.takeIf { Property.USER_UUID in visibleProperties }?.toString(),
                    deviceLocation.fixTime.takeIf { Property.FIX_TIME in visibleProperties }?.let { getDateTime(utc = it.toString()) },
                    deviceLocation.modifiedAt.takeIf { Property.MODIFIED_AT in visibleProperties }?.let { getDateTime(utc = it.toString()) },
                    deviceLocation.deletedAt?.takeIf { Property.DELETED_AT in visibleProperties }?.let { getDateTime(utc = it.toString()) },
                ),
                leadingContent = { Icon(imageVector = Icons.Default.LocationOn) }
            )
        }
    }
}

@PreviewLightDark
@Composable
private fun DeviceLocationListPreview() = Preview {
    val deviceLocation = DeviceLocation(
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
        speed = null,
    )
    val selected = deviceLocation.copy(uuid = uuid(), deviceTime = Instant.parse(input = "2026-11-09T18:00:00Z"))
    DeviceLocationList(
        items = persistentListOf(
            DeviceLocationItem(deviceLocation = deviceLocation, userName = "Vitor Ribeiro"),
            DeviceLocationItem(deviceLocation = selected, userName = "Vitor Ribeiro")
        ),
        visibleProperties = persistentSetOf(Property.DEVICE_TIME, Property.USER_NAME, Property.LATITUDE, Property.LONGITUDE, Property.PROVIDER, Property.ACCURACY),
        selectedUuid = selected.uuid.toString()
    )
}
