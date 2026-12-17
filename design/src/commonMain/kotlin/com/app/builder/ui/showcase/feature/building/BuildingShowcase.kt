package com.app.builder.ui.showcase.feature.building

import kotlin.time.Instant
import kotlin.uuid.Uuid
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.PersistentSet
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.persistentSetOf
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
import com.app.builder.domain.building.Building
import com.app.builder.ui.Preview
import com.app.builder.ui.feature.building.BuildingCard
import com.app.builder.ui.feature.building.BuildingItem
import com.app.builder.ui.feature.building.BuildingList
import com.app.builder.ui.showcase.ShowcaseSection

/** Displays the building list, the building list as a picker, and the building card read-only and editable. */
@Composable
fun BuildingShowcase() {
    Column(
        modifier = Modifier.padding(all = 16.dp),
        verticalArrangement = Arrangement.spacedBy(space = 32.dp),
    ) {
        ShowcaseSection(title = "List") { BuildingListPreview() }
        ShowcaseSection(title = "Picker list") { BuildingPickerListPreview() }
        ShowcaseSection(title = "Card") { BuildingCardPreview() }
        ShowcaseSection(title = "Editable card") { BuildingEditableCardPreview() }
    }
}

/** Four sample buildings with addresses and coordinates, the last one deleted. */
@Composable
private fun rememberBuildingItems(): ImmutableList<BuildingItem> = remember {
    persistentListOf(
        BuildingItem(
            building = Building(modifiedAt = Instant.parse(input = "2026-11-09T10:00:00Z"), name = "Headquarters", description = "Main office", address = "Avenida dos Aliados, Porto", latitude = 41.1579, longitude = -8.6291),
            latitude = "41.1579",
            longitude = "-8.6291"
        ),
        BuildingItem(
            building = Building(modifiedAt = Instant.parse(input = "2026-11-10T14:30:00Z"), name = "Warehouse", description = "Storage and loading bay", address = "Rua do Freixo, Porto", latitude = 41.1440, longitude = -8.5850),
            latitude = "41.1440",
            longitude = "-8.5850"
        ),
        BuildingItem(
            building = Building(modifiedAt = Instant.parse(input = "2026-11-11T08:15:00Z"), name = "Workshop", description = "Repairs", address = "Rua de Santa Catarina, Porto")
        ),
        BuildingItem(
            building = Building(modifiedAt = Instant.parse(input = "2026-11-12T09:00:00Z"), deletedAt = Instant.parse(input = "2026-11-12T09:00:00Z"), name = "Old Depot", description = "Closed", address = "Rua da Alegria, Porto")
        ),
    )
}

/** The building list with every property shown, the second building selected and a click selecting the clicked building. */
@Composable
private fun BuildingListPreview() {
    val items = rememberBuildingItems()
    var selectedUuid by remember { mutableStateOf(value = items[1].building.uuid.toString()) }
    BuildingList(
        modifier = Modifier.height(height = 240.dp),
        items = items,
        selectedUuid = selectedUuid,
        onClick = { selectedUuid = it.building.uuid.toString() }
    )
}

/** The building list as a picker with the first building ticked and a click ticking or unticking the clicked building. */
@Composable
private fun BuildingPickerListPreview() {
    val items = rememberBuildingItems()
    var checkedUuids: PersistentSet<Uuid> by remember { mutableStateOf(value = persistentSetOf(items[0].building.uuid)) }
    BuildingList(
        modifier = Modifier.height(height = 240.dp),
        items = items,
        checkedUuids = checkedUuids,
        onClick = { item ->
            val uuid = item.building.uuid
            checkedUuids = if (uuid in checkedUuids) checkedUuids.removing(element = uuid) else checkedUuids.adding(element = uuid)
        }
    )
}

/** The building card showing a building read-only, with the show map button. */
@Composable
private fun BuildingCardPreview() {
    val item = remember {
        BuildingItem(
            building = Building(modifiedAt = Instant.parse(input = "2026-11-09T10:00:00Z"), name = "Headquarters", description = "Main office", address = "Avenida dos Aliados, Porto", latitude = 41.1579, longitude = -8.6291),
            latitude = "41.1579",
            longitude = "-8.6291"
        )
    }
    BuildingCard(
        item = item,
        enabled = false,
        onShowMapClick = {}
    )
}

/** The building card in edit mode, with typed text changing the shown building and coordinates that are not numbers flagged as errors. */
@Composable
private fun BuildingEditableCardPreview() {
    var item by remember {
        mutableStateOf(
            value = BuildingItem(
                building = Building(modifiedAt = Instant.parse(input = "2026-11-10T14:30:00Z"), name = "Warehouse", description = "Storage and loading bay", address = "Rua do Freixo, Porto"),
                latitude = "41.1440",
                longitude = "-8.5850"
            )
        )
    }
    BuildingCard(
        item = item,
        enabled = true,
        onNameChange = { item = item.copy(building = item.building.copy(name = it)) },
        onDescriptionChange = { item = item.copy(building = item.building.copy(description = it)) },
        onAddressChange = { item = item.copy(building = item.building.copy(address = it)) },
        onLatitudeChange = { item = item.copy(latitude = it, latitudeError = it.isNotBlank() && it.toDoubleOrNull() == null) },
        onLongitudeChange = { item = item.copy(longitude = it, longitudeError = it.isNotBlank() && it.toDoubleOrNull() == null) },
        onUseLocationClick = {},
        onShowMapClick = {}
    )
}

/** Previews the building showcase in light and dark themes. */
@PreviewLightDark
@Composable
private fun BuildingShowcasePreview() = Preview {
    BuildingShowcase()
}
