package com.app.builder.ui.component.card

import kotlinx.collections.immutable.persistentListOf
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.tooling.preview.PreviewLightDark
import androidx.compose.ui.unit.dp
import com.app.builder.ui.InjectTranslations
import com.app.builder.ui.Preview
import com.app.builder.ui.component.field.AddressField
import com.app.builder.ui.component.field.FieldValue
import com.app.builder.ui.component.field.MetadataSection
import com.app.builder.ui.core.card.Card
import com.app.builder.ui.getDateTime

/**
 * A device location card, showing only the properties that are not `null`.
 *
 * @param modifier The [Modifier] to be applied to the root layout.
 * @param uuid The UUID of the device location.
 * @param modifiedAt The timestamp indicating when the device location was last updated, as a UTC ISO-8601 string shown as a localized date-time.
 * @param deletedAt The deletion timestamp of the device location, as a UTC ISO-8601 string shown as a localized date-time.
 * @param userUuid The UUID of the user of the device.
 * @param userName The name of the user of the device.
 * @param provider The source of the fix.
 * @param fixTime The time of the fix recorded by the location provider, as a UTC ISO-8601 string shown as a localized date-time.
 * @param deviceTime The time of the fix recorded by the device clock, as a UTC ISO-8601 string shown as a localized date-time.
 * @param latitude The latitude in degrees.
 * @param longitude The longitude in degrees.
 * @param onShowMapClick Callback for showing the device location on a map, or `null` to hide it.
 * @param altitude The altitude in meters.
 * @param accuracy The radial accuracy in meters.
 * @param bearing The bearing in degrees.
 * @param speed The speed in meters/second.
 */
@Composable
fun DeviceLocationCard(
    modifier: Modifier = Modifier,
    uuid: String? = null,
    modifiedAt: String? = null,
    deletedAt: String? = null,
    userUuid: String? = null,
    userName: String? = null,
    provider: String? = null,
    fixTime: String? = null,
    deviceTime: String? = null,
    latitude: String? = null,
    longitude: String? = null,
    onShowMapClick: (() -> Unit)? = null,
    altitude: String? = null,
    accuracy: String? = null,
    bearing: String? = null,
    speed: String? = null,
) {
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
                "device_location_user_name" to userName,
                "device_location_device_time" to deviceTime?.let { getDateTime(utc = it) },
                "device_location_fix_time" to fixTime?.let { getDateTime(utc = it) },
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
                latitude = latitude,
                longitudeLabel = "device_location_longitude",
                longitude = longitude,
                showMapLabel = "device_location_show_map",
                onShowMapClick = onShowMapClick
            )
            listOf(
                "device_location_accuracy" to accuracy?.let { "±$it m" },
                "device_location_altitude" to altitude?.let { "$it m" },
                "device_location_bearing" to bearing?.let { "$it°" },
                "device_location_speed" to speed?.let { "$it m/s" },
                "device_location_provider" to provider,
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
                    "device_location_uuid" to uuid,
                    "device_location_user_uuid" to userUuid,
                    "device_location_modified_at" to modifiedAt?.let { getDateTime(utc = it) },
                    "device_location_deleted_at" to deletedAt?.let { getDateTime(utc = it) },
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
            "device_location_latitude" to "Latitude",
            "device_location_longitude" to "Longitude",
            "device_location_accuracy" to "Accuracy",
            "device_location_modified_at" to "Modified At",
        )
    )
    DeviceLocationCard(
        modifiedAt = "2026-11-09T10:00:00Z",
        userName = "Vitor Ribeiro",
        deviceTime = "2026-11-09T09:00:00Z",
        latitude = "38.7223",
        longitude = "-9.1393",
        accuracy = "5.0"
    )
}
