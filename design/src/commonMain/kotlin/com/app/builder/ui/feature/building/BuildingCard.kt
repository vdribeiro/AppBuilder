package com.app.builder.ui.feature.building

import kotlin.time.Instant
import kotlinx.collections.immutable.persistentListOf
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.PreviewLightDark
import androidx.compose.ui.unit.dp
import com.app.builder.domain.Building
import com.app.builder.ui.InjectTranslations
import com.app.builder.ui.Preview
import com.app.builder.ui.component.field.AddressField
import com.app.builder.ui.component.field.LinkSection
import com.app.builder.ui.component.field.MetadataSection
import com.app.builder.ui.component.field.TextField
import com.app.builder.ui.core.card.Card
import com.app.builder.ui.getDateTime

/**
 * A building card, showing every property of the building, or none while [item] is `null`.
 *
 * @param modifier The [Modifier] to be applied to the root layout.
 * @param item The building to show, or `null` while it's still loading.
 * @param enabled Whether the building's properties can be edited.
 * @param onNameChange Callback for when the name changes.
 * @param onDescriptionChange Callback for when the description changes.
 * @param onAddressChange Callback for when the address changes.
 * @param onLatitudeChange Callback for when the latitude changes.
 * @param latitudeError Whether the latitude is invalid.
 * @param onLongitudeChange Callback for when the longitude changes.
 * @param longitudeError Whether the longitude is invalid.
 * @param onUseLocationClick Callback for filling the coordinates, or `null` to hide it.
 * @param onShowMapClick Callback for showing the building on a map, or `null` to hide it.
 * @param links A slot rendered above the metadata, typically a [LinkSection].
 */
@Composable
fun BuildingCard(
    modifier: Modifier = Modifier,
    item: BuildingItem? = null,
    enabled: Boolean = false,
    onNameChange: (String) -> Unit = {},
    onDescriptionChange: (String) -> Unit = {},
    onAddressChange: (String) -> Unit = {},
    onLatitudeChange: (String) -> Unit = {},
    latitudeError: Boolean = false,
    onLongitudeChange: (String) -> Unit = {},
    longitudeError: Boolean = false,
    onUseLocationClick: (() -> Unit)? = null,
    onShowMapClick: (() -> Unit)? = null,
    links: @Composable () -> Unit = {},
) {
    val building = item?.building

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
            if (building != null) {
                TextField(
                    label = "building_name",
                    value = building.name,
                    editing = enabled,
                    onValueChange = onNameChange
                )
                TextField(
                    label = "building_description",
                    value = building.description,
                    editing = enabled,
                    onValueChange = onDescriptionChange,
                    maxLines = Int.MAX_VALUE
                )
            }
            AddressField(
                editing = enabled,
                addressLabel = "building_address",
                address = building?.address,
                onAddressChange = onAddressChange,
                latitudeLabel = "building_latitude",
                latitude = item?.latitude,
                onLatitudeChange = onLatitudeChange,
                latitudeError = latitudeError,
                longitudeLabel = "building_longitude",
                longitude = item?.longitude,
                onLongitudeChange = onLongitudeChange,
                longitudeError = longitudeError,
                useLocationLabel = "building_use_location",
                onUseLocationClick = onUseLocationClick,
                showMapLabel = "building_show_map",
                onShowMapClick = onShowMapClick
            )
            links()
            MetadataSection(
                entries = persistentListOf(
                    "building_uuid" to building?.uuid?.toString(),
                    "building_modified_at" to building?.modifiedAt?.let { getDateTime(utc = it.toString()) },
                    "building_deleted_at" to building?.deletedAt?.let { getDateTime(utc = it.toString()) },
                )
            )
        }
    }
}

@PreviewLightDark
@Composable
private fun BuildingCardPreview() = Preview {
    InjectTranslations(
        translations = mapOf(
            "building_name" to "Name",
            "building_description" to "Description",
            "building_address" to "Address",
            "building_latitude" to "Latitude",
            "building_longitude" to "Longitude",
            "building_use_location" to "Use my location",
            "building_modified_at" to "Modified At",
        )
    )
    Column(verticalArrangement = Arrangement.spacedBy(space = 8.dp)) {
        BuildingCard(
            item = BuildingItem(
                building = Building(modifiedAt = Instant.parse(input = "2026-11-09T10:00:00Z"), name = "Building", description = "Noice!", address = "Avenida dos Aliados, Porto"),
                latitude = "41.1579",
                longitude = "-8.6291"
            ),
            enabled = false
        )
        BuildingCard(
            item = BuildingItem(
                building = Building(name = "Building", description = "Noice!", address = "Avenida dos Aliados, Porto"),
                latitude = "91",
                longitude = ""
            ),
            enabled = true,
            latitudeError = true,
            onUseLocationClick = {}
        )
    }
}

@PreviewLightDark
@Composable
private fun BuildingCardLoadingPreview() = Preview {
    BuildingCard()
}
