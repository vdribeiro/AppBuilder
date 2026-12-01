package com.app.builder.ui.component.card

import kotlinx.collections.immutable.persistentListOf
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.tooling.preview.PreviewLightDark
import androidx.compose.ui.unit.dp
import com.app.builder.ui.InjectTranslations
import com.app.builder.ui.LocalTypography
import com.app.builder.ui.Preview
import com.app.builder.ui.component.field.DateTimeField
import com.app.builder.ui.component.field.FieldValue
import com.app.builder.ui.component.field.MetadataSection
import com.app.builder.ui.component.field.TextField
import com.app.builder.ui.core.button.Chip
import com.app.builder.ui.core.card.Card
import com.app.builder.ui.core.text.Text
import com.app.builder.ui.getDateTime
import com.app.builder.ui.getTranslation

/**
 * A device location card, showing only the properties that are not `null`.
 *
 * @param modifier The [Modifier] to be applied to the root layout.
 * @param enabled Whether the device location's user, device time, latitude and longitude can be edited.
 * @param uuid The UUID of the device location.
 * @param modifiedAt The timestamp indicating when the device location was last stored, as a UTC ISO-8601 string shown as a localized date-time.
 * @param deletedAt The deletion timestamp of the device location, as a UTC ISO-8601 string shown as a localized date-time.
 * @param userUuid The UUID of the user of the device.
 * @param userName The name of the user of the device.
 * @param onUserClick Callback for when the user is clicked while [enabled], or `null` when the user cannot be changed.
 * @param provider The source of the fix.
 * @param fixTime The time of the fix recorded by the location provider, as a UTC ISO-8601 string shown as a localized date-time.
 * @param deviceTime The time of the fix recorded by the device clock, as a UTC ISO-8601 string shown as a localized date-time.
 * @param onDeviceTimeChange Callback for when the device time changes, with the new time as a UTC ISO-8601 string.
 * @param latitude The latitude in degrees, as typed.
 * @param onLatitudeChange Callback for when the latitude changes.
 * @param latitudeError Whether the latitude is invalid.
 * @param longitude The longitude in degrees, as typed.
 * @param onLongitudeChange Callback for when the longitude changes.
 * @param longitudeError Whether the longitude is invalid.
 * @param altitude The altitude in meters.
 * @param accuracy The radial accuracy in meters.
 * @param bearing The bearing in degrees.
 * @param speed The speed in meters/second.
 */
@Composable
fun DeviceLocationCard(
    modifier: Modifier = Modifier,
    enabled: Boolean = false,
    uuid: String? = null,
    modifiedAt: String? = null,
    deletedAt: String? = null,
    userUuid: String? = null,
    userName: String? = null,
    onUserClick: (() -> Unit)? = null,
    provider: String? = null,
    fixTime: String? = null,
    deviceTime: String? = null,
    onDeviceTimeChange: (String) -> Unit = {},
    latitude: String? = null,
    onLatitudeChange: (String) -> Unit = {},
    latitudeError: Boolean = false,
    longitude: String? = null,
    onLongitudeChange: (String) -> Unit = {},
    longitudeError: Boolean = false,
    altitude: String? = null,
    accuracy: String? = null,
    bearing: String? = null,
    speed: String? = null,
) {
    val typography = LocalTypography.current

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
            if (enabled && onUserClick != null) Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(space = 4.dp),
            ) {
                Text(
                    text = getTranslation(key = "device_location_user_name"),
                    maxLines = 1,
                    style = typography.labelMedium
                )
                Chip(
                    modifier = Modifier.testTag(tag = "device_location_user_pick"),
                    text = userName,
                    onClick = onUserClick
                )
            } else userName?.let {
                FieldValue(
                    modifier = Modifier.testTag(tag = "device_location_user_name"),
                    label = "device_location_user_name",
                    value = it
                )
            }
            deviceTime?.let {
                DateTimeField(
                    modifier = Modifier.testTag(tag = "device_location_device_time"),
                    label = "device_location_device_time",
                    value = it,
                    editing = enabled,
                    confirmLabel = "device_location_picker_apply",
                    dismissLabel = "device_location_picker_cancel",
                    onValueChange = onDeviceTimeChange
                )
            }
            latitude?.let {
                TextField(
                    modifier = Modifier.testTag(tag = "device_location_latitude"),
                    label = "device_location_latitude",
                    value = it,
                    editing = enabled,
                    onValueChange = onLatitudeChange,
                    keyboardType = KeyboardType.Decimal,
                    isError = latitudeError
                )
            }
            longitude?.let {
                TextField(
                    modifier = Modifier.testTag(tag = "device_location_longitude"),
                    label = "device_location_longitude",
                    value = it,
                    editing = enabled,
                    onValueChange = onLongitudeChange,
                    keyboardType = KeyboardType.Decimal,
                    isError = longitudeError
                )
            }
            listOf(
                "device_location_fix_time" to fixTime?.let { getDateTime(utc = it) },
                "device_location_accuracy" to accuracy?.let { "±$it m" },
                "device_location_altitude" to altitude?.let { "$it m" },
                "device_location_bearing" to bearing?.let { "$it°" },
                "device_location_speed" to speed?.let { "$it m/s" },
                "device_location_provider" to provider,
            ).forEach { (label, value) ->
                value?.let {
                    FieldValue(
                        modifier = Modifier.testTag(tag = label),
                        label = label,
                        value = it,
                        selectable = true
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
