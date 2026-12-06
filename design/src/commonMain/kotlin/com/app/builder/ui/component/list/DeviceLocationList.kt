package com.app.builder.ui.component.list

import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.tooling.preview.PreviewLightDark
import androidx.compose.ui.unit.dp
import com.app.builder.core.security.uuid
import com.app.builder.ui.Preview
import com.app.builder.ui.core.image.Icon
import com.app.builder.ui.core.list.LazyColumn
import com.app.builder.ui.getDateTime

/**
 * Device location list.
 *
 * @param modifier The [Modifier] to be applied to the root layout.
 * @param items An [ImmutableList] of [DeviceLocationItem]s.
 * @param scrollToUuid UUID of the item the list scrolls to when it is not fully visible, or `null` for none.
 * @param contentPadding The padding around the rows, scrolled along with them.
 * @param onClick A callback invoked when an item is selected by the user.
 */
@Composable
fun DeviceLocationList(
    modifier: Modifier = Modifier,
    items: ImmutableList<DeviceLocationItem> = persistentListOf(),
    scrollToUuid: String? = null,
    contentPadding: PaddingValues = PaddingValues(all = 0.dp),
    onClick: (DeviceLocationItem) -> Unit = {}
) {
    val state = rememberLazyListState()
    ScrollToItem(state = state, items = items, key = scrollToUuid) { it.uuid }

    LazyColumn(
        modifier = modifier
            .testTag(tag = "device_location_list")
            .fillMaxSize(),
        state = state,
        contentPadding = contentPadding,
        horizontalAlignment = Alignment.Start,
    ) {
        itemsIndexed(items = items, key = { _, item -> item.uuid }) { index, item ->
            EntityRow(
                modifier = Modifier
                    .testTag(tag = "device_location_row_$index")
                    .clickable { onClick(item) },
                selected = item.selected,
                deleted = item.deleted,
                headline = item.deviceTime?.let { getDateTime(utc = it) },
                supporting = listOfNotNull(
                    item.userName,
                    listOfNotNull(item.latitude, item.longitude).takeIf { it.isNotEmpty() }?.joinToString(separator = ", "),
                    listOfNotNull(
                        item.provider,
                        item.accuracy?.let { "±$it m" },
                        item.altitude?.let { "$it m" },
                        item.bearing?.let { "$it°" },
                        item.speed?.let { "$it m/s" },
                    ).takeIf { it.isNotEmpty() }?.joinToString(separator = " · "),
                ).takeIf { it.isNotEmpty() }?.joinToString(separator = "\n"),
                metadata = listOf(
                    item.uuid.takeIf { item.uuidVisible },
                    item.userUuid,
                    item.fixTime?.let { getDateTime(utc = it) },
                    item.modifiedAt?.let { getDateTime(utc = it) },
                    item.deletedAt?.let { getDateTime(utc = it) },
                ),
                leadingContent = { Icon(imageVector = Icons.Default.LocationOn) }
            )
        }
    }
}

/**
 * Device location item.
 *
 * @property uuid A unique identifier of the device location. Defaults to a random UUID.
 * @property selected Whether the device location is the one currently open.
 * @property deleted Whether the device location is deleted.
 * @property uuidVisible Whether the UUID is shown on the row.
 * @property modifiedAt The timestamp indicating when this device location was last updated, as a UTC ISO-8601 string shown as a localized date-time.
 * @property deletedAt The timestamp indicating when this device location was last deleted, as a UTC ISO-8601 string shown as a localized date-time.
 * @property userUuid The UUID of the user of the device. Defaults to `null`.
 * @property userName The name of the user of the device. Defaults to `null`.
 * @property provider The source of the fix. Defaults to `null`.
 * @property fixTime The time of the fix recorded by the location provider, as a UTC ISO-8601 string shown as a localized date-time. Defaults to `null`.
 * @property deviceTime The time of the fix recorded by the device clock, as a UTC ISO-8601 string shown as a localized date-time. Defaults to `null`.
 * @property latitude The latitude in degrees. Defaults to `null`.
 * @property longitude The longitude in degrees. Defaults to `null`.
 * @property altitude The altitude in meters. Defaults to `null`.
 * @property accuracy The radial accuracy in meters. Defaults to `null`.
 * @property bearing The bearing in degrees. Defaults to `null`.
 * @property speed The speed in meters/second. Defaults to `null`.
 */
@Stable
data class DeviceLocationItem(
    val uuid: String = uuid().toString(),
    val selected: Boolean = false,
    val deleted: Boolean = false,
    val uuidVisible: Boolean = false,
    val modifiedAt: String? = null,
    val deletedAt: String? = null,
    val userUuid: String? = null,
    val userName: String? = null,
    val provider: String? = null,
    val fixTime: String? = null,
    val deviceTime: String? = null,
    val latitude: String? = null,
    val longitude: String? = null,
    val altitude: String? = null,
    val accuracy: String? = null,
    val bearing: String? = null,
    val speed: String? = null,
)

@PreviewLightDark
@Composable
private fun DeviceLocationListPreview() = Preview {
    DeviceLocationList(
        items = persistentListOf(
            DeviceLocationItem(
                deviceTime = "2026-11-09T09:00:00Z",
                userName = "Vitor Ribeiro",
                latitude = "38.7223",
                longitude = "-9.1393"
            ),
            DeviceLocationItem(
                deviceTime = "2026-11-09T18:00:00Z",
                userName = "Vitor Ribeiro",
                latitude = "38.7223",
                longitude = "-9.1393",
                provider = "gps",
                accuracy = "5.0",
                selected = true
            )
        )
    )
}
