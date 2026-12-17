package com.app.builder.ui.showcase.feature.equipment

import kotlin.time.Instant
import kotlin.uuid.Uuid
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.PersistentSet
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.persistentSetOf
import kotlinx.collections.immutable.toImmutableList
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
import com.app.builder.domain.equipment.Equipment
import com.app.builder.ui.Preview
import com.app.builder.ui.feature.equipment.EquipmentCard
import com.app.builder.ui.feature.equipment.EquipmentItem
import com.app.builder.ui.feature.equipment.EquipmentList
import com.app.builder.ui.showcase.ShowcaseSection

/** Displays the equipment list, the equipment list as a picker, and the equipment card read-only and editable. */
@Composable
fun EquipmentShowcase() {
    Column(
        modifier = Modifier.padding(all = 16.dp),
        verticalArrangement = Arrangement.spacedBy(space = 32.dp),
    ) {
        ShowcaseSection(title = "List") { EquipmentListPreview() }
        ShowcaseSection(title = "Picker list") { EquipmentPickerListPreview() }
        ShowcaseSection(title = "Card") { EquipmentCardPreview() }
        ShowcaseSection(title = "Editable card") { EquipmentEditableCardPreview() }
    }
}

/** Four sample equipments: two working, one malfunctioning and one deleted. */
@Composable
private fun rememberEquipmentItems(): ImmutableList<EquipmentItem> = remember {
    persistentListOf(
        EquipmentItem(equipment = Equipment(modifiedAt = Instant.parse(input = "2026-11-09T10:00:00Z"), name = "Air Compressor", description = "Workshop")),
        EquipmentItem(equipment = Equipment(modifiedAt = Instant.parse(input = "2026-11-10T14:30:00Z"), name = "Freight Elevator", description = "Loading bay", status = Equipment.Status.MALFUNCTIONING)),
        EquipmentItem(equipment = Equipment(modifiedAt = Instant.parse(input = "2026-11-11T08:15:00Z"), name = "Generator", description = "Backup power, roof")),
        EquipmentItem(equipment = Equipment(modifiedAt = Instant.parse(input = "2026-11-12T09:00:00Z"), deletedAt = Instant.parse(input = "2026-11-12T09:00:00Z"), name = "Concrete Mixer", description = "Sold")),
    )
}

/** The equipment list with every property shown, the second equipment selected and a click selecting the clicked equipment. */
@Composable
private fun EquipmentListPreview() {
    val items = rememberEquipmentItems()
    var selectedUuid by remember { mutableStateOf(value = items[1].equipment.uuid.toString()) }
    EquipmentList(
        modifier = Modifier.height(height = 240.dp),
        items = items,
        selectedUuid = selectedUuid,
        onClick = { selectedUuid = it.equipment.uuid.toString() }
    )
}

/** The equipment list as a picker with the first equipment ticked and a click ticking or unticking the clicked equipment. */
@Composable
private fun EquipmentPickerListPreview() {
    val items = rememberEquipmentItems()
    var checkedUuids: PersistentSet<Uuid> by remember { mutableStateOf(value = persistentSetOf(items[0].equipment.uuid)) }
    EquipmentList(
        modifier = Modifier.height(height = 240.dp),
        items = items,
        checkedUuids = checkedUuids,
        onClick = { item ->
            val uuid = item.equipment.uuid
            checkedUuids = if (uuid in checkedUuids) checkedUuids.removing(element = uuid) else checkedUuids.adding(element = uuid)
        }
    )
}

/** The equipment card showing an equipment read-only. */
@Composable
private fun EquipmentCardPreview() {
    val item = remember {
        EquipmentItem(equipment = Equipment(modifiedAt = Instant.parse(input = "2026-11-09T10:00:00Z"), name = "Air Compressor", description = "Workshop"))
    }
    val statuses = remember { Equipment.Status.entries.toImmutableList() }
    EquipmentCard(
        item = item,
        enabled = false,
        statuses = statuses
    )
}

/** The equipment card in edit mode, with typed text and the chosen status changing the shown equipment. */
@Composable
private fun EquipmentEditableCardPreview() {
    var item by remember {
        mutableStateOf(value = EquipmentItem(equipment = Equipment(modifiedAt = Instant.parse(input = "2026-11-10T14:30:00Z"), name = "Freight Elevator", description = "Loading bay", status = Equipment.Status.MALFUNCTIONING)))
    }
    val statuses = remember { Equipment.Status.entries.toImmutableList() }
    EquipmentCard(
        item = item,
        enabled = true,
        statuses = statuses,
        onNameChange = { item = item.copy(equipment = item.equipment.copy(name = it)) },
        onDescriptionChange = { item = item.copy(equipment = item.equipment.copy(description = it)) },
        onStatusChange = { item = item.copy(equipment = item.equipment.copy(status = it)) }
    )
}

/** Previews the equipment showcase in light and dark themes. */
@PreviewLightDark
@Composable
private fun EquipmentShowcasePreview() = Preview {
    EquipmentShowcase()
}
