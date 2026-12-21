package com.app.builder.ui.feature.equipment

import kotlin.time.Instant
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.tooling.preview.PreviewLightDark
import androidx.compose.ui.unit.dp
import com.app.builder.domain.equipment.Equipment
import com.app.builder.ui.InjectTranslations
import com.app.builder.ui.Preview
import com.app.builder.ui.component.field.ChoiceField
import com.app.builder.ui.component.field.LinkSection
import com.app.builder.ui.component.field.MetadataSection
import com.app.builder.ui.component.field.TextField
import com.app.builder.ui.core.card.Card
import com.app.builder.ui.getDateTime

/**
 * An equipment card, showing every property of the equipment, or none while [item] is `null`.
 *
 * @param modifier The [Modifier] to be applied to the root layout.
 * @param item The equipment to show, or `null` while it's still loading.
 * @param enabled Whether the equipment's properties can be edited.
 * @param statuses Every status the equipment can be in, in selection order.
 * @param onNameChange Callback for when the name changes.
 * @param onDescriptionChange Callback for when the description changes.
 * @param onStatusChange Callback for when a status is selected.
 * @param links A slot rendered above the metadata, typically a [LinkSection].
 */
@Composable
fun EquipmentCard(
    modifier: Modifier = Modifier,
    item: EquipmentItem? = null,
    enabled: Boolean = false,
    statuses: ImmutableList<Equipment.Status> = persistentListOf(),
    onNameChange: (String) -> Unit = {},
    onDescriptionChange: (String) -> Unit = {},
    onStatusChange: (Equipment.Status) -> Unit = {},
    links: @Composable () -> Unit = {},
) {
    val equipment = item?.equipment
    val statusKeys = remember(statuses) { statuses.map { it.translationKey }.toImmutableList() }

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
            if (equipment != null) {
                TextField(
                    label = "equipment_name",
                    value = equipment.name,
                    editing = enabled,
                    onValueChange = onNameChange
                )
                TextField(
                    label = "equipment_description",
                    value = equipment.description,
                    editing = enabled,
                    onValueChange = onDescriptionChange,
                    maxLines = Int.MAX_VALUE
                )
                ChoiceField(
                    modifier = Modifier.testTag(tag = "equipment_status"),
                    label = "equipment_status",
                    selected = equipment.status.translationKey,
                    options = statusKeys,
                    editing = enabled,
                    onSelect = { key -> statuses.firstOrNull { it.translationKey == key }?.let(onStatusChange) }
                )
            }
            links()
            MetadataSection(
                entries = persistentListOf(
                    "equipment_uuid" to equipment?.uuid?.toString(),
                    "equipment_created_at" to equipment?.createdAt?.let { getDateTime(utc = it.toString()) },
                    "equipment_modified_at" to equipment?.modifiedAt?.let { getDateTime(utc = it.toString()) },
                    "equipment_deleted_at" to equipment?.deletedAt?.let { getDateTime(utc = it.toString()) },
                )
            )
        }
    }
}

/** The translation key of the equipment status's label. */
internal val Equipment.Status.translationKey: String
    get() = when (this) {
        Equipment.Status.WORKING -> "equipment_status_working"
        Equipment.Status.MALFUNCTIONING -> "equipment_status_malfunctioning"
    }

@PreviewLightDark
@Composable
private fun EquipmentCardPreview() = Preview {
    InjectTranslations(
        translations = mapOf(
            "equipment_name" to "Name",
            "equipment_description" to "Description",
            "equipment_status" to "Status",
            "equipment_status_working" to "Working",
            "equipment_status_malfunctioning" to "Malfunctioning",
            "equipment_modified_at" to "Modified At",
        )
    )
    val statuses = Equipment.Status.entries.toImmutableList()
    Column(verticalArrangement = Arrangement.spacedBy(space = 8.dp)) {
        EquipmentCard(
            item = EquipmentItem(equipment = Equipment(modifiedAt = Instant.parse(input = "2026-11-09T10:00:00Z"), name = "Equipment", description = "Noice!")),
            enabled = false,
            statuses = statuses
        )
        EquipmentCard(
            item = EquipmentItem(equipment = Equipment(name = "Equipment", description = "Noice!", status = Equipment.Status.MALFUNCTIONING)),
            enabled = true,
            statuses = statuses
        )
    }
}

@PreviewLightDark
@Composable
private fun EquipmentCardLoadingPreview() = Preview {
    EquipmentCard()
}
