package com.app.builder.ui.feature.devicelocation

import kotlin.time.Instant
import kotlinx.collections.immutable.persistentListOf
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.tooling.preview.PreviewLightDark
import androidx.compose.ui.unit.dp
import com.app.builder.core.security.uuid
import com.app.builder.domain.devicelocation.DeviceLocation
import com.app.builder.ui.InjectTranslations
import com.app.builder.ui.Preview
import com.app.builder.ui.component.field.AddressField
import com.app.builder.ui.component.field.FieldValue
import com.app.builder.ui.component.field.MetadataSection
import com.app.builder.ui.core.card.Card
import com.app.builder.ui.getDateTime

/**
 * A device location card, showing every property the device location has, or none while [item] is `null`.
 *
 * @param modifier The [Modifier] to be applied to the root layout.
 * @param item The device location to show, or `null` while it's still loading.
 * @param onShowMapClick Callback for showing the device location on a map, or `null` to hide it.
 */
@Composable
fun DeviceLocationCard(
    modifier: Modifier = Modifier,
    item: DeviceLocationItem? = null,
    onShowMapClick: (() -> Unit)? = null,
) {
    val deviceLocation = item?.deviceLocation

    Card(
        modifier = modifier
            .fillMaxWidth()
            .padding(all = 8.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 8.dp),
        ) {
            listOf(
                "device_location_user_name" to item?.userName,
                "device_location_device_time" to deviceLocation?.deviceTime?.let { getDateTime(utc = it.toString()) },
                "device_location_fix_time" to deviceLocation?.fixTime?.let { getDateTime(utc = it.toString()) },
            ).forEach { [label, value] ->
                value?.let {
                    FieldValue(
                        modifier = Modifier.testTag(tag = label),
                        label = label,
                        value = it
                    )
                }
            }
            AddressField(
                latitudeLabel = "device_location_latitude",
                latitude = deviceLocation?.latitude?.toString(),
                longitudeLabel = "device_location_longitude",
                longitude = deviceLocation?.longitude?.toString(),
                showMapLabel = "device_location_show_map",
                onShowMapClick = onShowMapClick
            )
            listOf(
                "device_location_accuracy" to deviceLocation?.accuracy?.let { "±${it.rounded()} m" },
                "device_location_altitude" to deviceLocation?.altitude?.let { "${it.rounded()} m" },
                "device_location_bearing" to deviceLocation?.bearing?.let { "${it.rounded()}°" },
                "device_location_speed" to deviceLocation?.speed?.let { "${it.rounded()} m/s" },
                "device_location_provider" to deviceLocation?.provider,
            ).forEach { [label, value] ->
                value?.let {
                    FieldValue(
                        modifier = Modifier.testTag(tag = label),
                        label = label,
                        value = it
                    )
                }
            }
            MetadataSection(
                entries = persistentListOf(
                    "device_location_uuid" to deviceLocation?.uuid?.toString(),
                    "device_location_user_uuid" to deviceLocation?.userUuid?.toString(),
                    "device_location_created_at" to deviceLocation?.createdAt?.let { getDateTime(utc = it.toString()) },
                    "device_location_modified_at" to deviceLocation?.modifiedAt?.let { getDateTime(utc = it.toString()) },
                    "device_location_deleted_at" to deviceLocation?.deletedAt?.let { getDateTime(utc = it.toString()) },
                )
            )
        }
    }
}

@PreviewLightDark
@Composable
private fun DeviceLocationCardPreview() = Preview {
    InjectTranslations(
        translations = mapOf(
            "device_location_user_name" to "User Name",
            "device_location_device_time" to "Device time",
            "device_location_fix_time" to "Fix time",
            "device_location_latitude" to "Latitude",
            "device_location_longitude" to "Longitude",
            "device_location_accuracy" to "Accuracy",
            "device_location_provider" to "Provider",
            "device_location_modified_at" to "Modified At",
        )
    )
    DeviceLocationCard(
        item = DeviceLocationItem(
            deviceLocation = DeviceLocation(
                uuid = uuid(),
                modifiedAt = Instant.parse(input = "2026-11-09T10:00:00Z"),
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
            ),
            userName = "Vitor Ribeiro"
        )
    )
}

@PreviewLightDark
@Composable
private fun DeviceLocationCardLoadingPreview() = Preview {
    DeviceLocationCard()
}
