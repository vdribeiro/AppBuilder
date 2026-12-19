package com.app.builder.ui.feature.equipment

import kotlin.time.Instant
import kotlin.uuid.Uuid
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.ImmutableSet
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.persistentSetOf
import kotlinx.collections.immutable.toImmutableSet
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Error
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.tooling.preview.PreviewLightDark
import com.app.builder.domain.equipment.Equipment
import com.app.builder.domain.equipment.Equipment.Property
import com.app.builder.ui.Preview
import com.app.builder.ui.component.list.EntityRow
import com.app.builder.ui.component.list.ScrollToItem
import com.app.builder.ui.core.image.Icon
import com.app.builder.ui.core.list.LazyColumn
import com.app.builder.ui.getDateTime

/**
 * Equipment list, showing on each row only the properties in [visibleProperties].
 *
 * @param modifier The [Modifier] to be applied to the root layout.
 * @param items An [ImmutableList] of [EquipmentItem]s.
 * @param visibleProperties The equipment properties shown on each row.
 * @param selectedUuid UUID of the equipment that is currently open, shown as selected, or `null` for none.
 * @param checkedUuids UUIDs of the equipments ticked in a picker, or `null` outside a picker, where rows have no checkbox.
 * @param scrollToUuid UUID of the item the list scrolls to when it is not fully visible, or `null` for none.
 * @param onClick A callback invoked when an item is selected by the user.
 */
@Composable
fun EquipmentList(
    modifier: Modifier = Modifier,
    items: ImmutableList<EquipmentItem> = persistentListOf(),
    visibleProperties: ImmutableSet<Property> = Property.entries.toImmutableSet(),
    selectedUuid: String? = null,
    checkedUuids: ImmutableSet<Uuid>? = null,
    scrollToUuid: String? = null,
    onClick: (EquipmentItem) -> Unit = {}
) {
    val state = rememberLazyListState()
    ScrollToItem(state = state, items = items, key = scrollToUuid) { it.equipment.uuid.toString() }

    LazyColumn(
        modifier = modifier
            .testTag(tag = "equipment_list")
            .fillMaxSize(),
        state = state,
        horizontalAlignment = Alignment.Start,
    ) {
        itemsIndexed(items = items, key = { _, item -> item.equipment.uuid.toString() }) { index, item ->
            val equipment = item.equipment
            val uuid = equipment.uuid.toString()
            EntityRow(
                modifier = Modifier
                    .testTag(tag = "equipment_row_$index")
                    .clickable { onClick(item) },
                selected = uuid == selectedUuid,
                deleted = equipment.deletedAt != null,
                checked = checkedUuids?.contains(element = equipment.uuid),
                headline = equipment.name.takeIf { Property.NAME in visibleProperties },
                supporting = equipment.description.takeIf { Property.DESCRIPTION in visibleProperties },
                metadata = listOf(
                    uuid.takeIf { Property.UUID in visibleProperties },
                    equipment.createdAt.takeIf { Property.CREATED_AT in visibleProperties }?.let { getDateTime(utc = it.toString()) },
                    equipment.modifiedAt.takeIf { Property.MODIFIED_AT in visibleProperties }?.let { getDateTime(utc = it.toString()) },
                    equipment.deletedAt?.takeIf { Property.DELETED_AT in visibleProperties }?.let { getDateTime(utc = it.toString()) },
                ),
                leadingContent = if (Property.STATUS in visibleProperties) {
                    { Icon(imageVector = if (equipment.status == Equipment.Status.MALFUNCTIONING) Icons.Default.Error else Icons.Default.CheckCircle) }
                } else null
            )
        }
    }
}

@PreviewLightDark
@Composable
private fun EquipmentListPreview() = Preview {
    val selected = Equipment(name = "More things", description = "Shiny", status = Equipment.Status.MALFUNCTIONING)
    EquipmentList(
        items = persistentListOf(
            EquipmentItem(equipment = Equipment(name = "Things")),
            EquipmentItem(equipment = selected),
            EquipmentItem(equipment = Equipment(name = "Gone", deletedAt = Instant.parse(input = "2026-11-09T10:00:00Z")))
        ),
        visibleProperties = persistentSetOf(Property.NAME, Property.DESCRIPTION, Property.STATUS),
        selectedUuid = selected.uuid.toString()
    )
}

@PreviewLightDark
@Composable
private fun EquipmentListPickerPreview() = Preview {
    val checked = Equipment(name = "Air Compressor")
    EquipmentList(
        items = persistentListOf(
            EquipmentItem(equipment = checked),
            EquipmentItem(equipment = Equipment(name = "Freight Elevator"))
        ),
        visibleProperties = persistentSetOf(Property.NAME),
        checkedUuids = persistentSetOf(checked.uuid)
    )
}
