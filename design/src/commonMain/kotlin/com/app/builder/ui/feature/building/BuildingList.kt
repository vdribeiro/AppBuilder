package com.app.builder.ui.feature.building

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
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.tooling.preview.PreviewLightDark
import com.app.builder.domain.building.Building
import com.app.builder.domain.building.Building.Property
import com.app.builder.ui.Preview
import com.app.builder.ui.component.list.EntityRow
import com.app.builder.ui.component.list.ScrollToItem
import com.app.builder.ui.core.list.LazyColumn
import com.app.builder.ui.getDateTime

/**
 * Building list, showing on each row only the properties in [visibleProperties].
 *
 * @param modifier The [Modifier] to be applied to the root layout.
 * @param items An [ImmutableList] of [BuildingItem]s.
 * @param visibleProperties The building properties shown on each row.
 * @param selectedUuid UUID of the building that is currently open, shown as selected, or `null` for none.
 * @param checkedUuids UUIDs of the buildings ticked in a picker, or `null` outside a picker, where rows have no checkbox.
 * @param scrollToUuid UUID of the item the list scrolls to when it is not fully visible, or `null` for none.
 * @param onClick A callback invoked when an item is selected by the user.
 */
@Composable
fun BuildingList(
    modifier: Modifier = Modifier,
    items: ImmutableList<BuildingItem> = persistentListOf(),
    visibleProperties: ImmutableSet<Property> = Property.entries.toImmutableSet(),
    selectedUuid: String? = null,
    checkedUuids: ImmutableSet<Uuid>? = null,
    scrollToUuid: String? = null,
    onClick: (BuildingItem) -> Unit = {}
) {
    val state = rememberLazyListState()
    ScrollToItem(state = state, items = items, key = scrollToUuid) { it.building.uuid.toString() }

    LazyColumn(
        modifier = modifier
            .testTag(tag = "building_list")
            .fillMaxSize(),
        state = state,
        horizontalAlignment = Alignment.Start,
    ) {
        itemsIndexed(items = items, key = { _, item -> item.building.uuid.toString() }) { index, item ->
            val building = item.building
            val uuid = building.uuid.toString()
            EntityRow(
                modifier = Modifier
                    .testTag(tag = "building_row_$index")
                    .clickable { onClick(item) },
                selected = uuid == selectedUuid,
                deleted = building.deletedAt != null,
                checked = checkedUuids?.contains(element = building.uuid),
                headline = building.name.takeIf { Property.NAME in visibleProperties },
                supporting = listOfNotNull(
                    listOfNotNull(
                        building.address.takeIf { Property.ADDRESS in visibleProperties },
                        building.description.takeIf { Property.DESCRIPTION in visibleProperties },
                    ).filter { it.isNotBlank() }.takeIf { it.isNotEmpty() }?.joinToString(separator = " · "),
                    listOfNotNull(building.latitude, building.longitude)
                        .takeIf { Property.COORDINATES in visibleProperties && it.isNotEmpty() }
                        ?.joinToString(separator = ", "),
                ).joinToString(separator = "\n"),
                metadata = listOf(
                    uuid.takeIf { Property.UUID in visibleProperties },
                    building.createdAt.takeIf { Property.CREATED_AT in visibleProperties }?.let { getDateTime(utc = it.toString()) },
                    building.modifiedAt.takeIf { Property.MODIFIED_AT in visibleProperties }?.let { getDateTime(utc = it.toString()) },
                    building.deletedAt?.takeIf { Property.DELETED_AT in visibleProperties }?.let { getDateTime(utc = it.toString()) },
                )
            )
        }
    }
}

@PreviewLightDark
@Composable
private fun BuildingListPreview() = Preview {
    val selected = Building(name = "More things", description = "Shiny", address = "Avenida dos Aliados, Porto", latitude = 41.1579, longitude = -8.6291)
    BuildingList(
        items = persistentListOf(
            BuildingItem(building = Building(name = "Things")),
            BuildingItem(building = selected),
            BuildingItem(building = Building(name = "Gone", deletedAt = Instant.parse(input = "2026-11-09T10:00:00Z")))
        ),
        visibleProperties = persistentSetOf(Property.NAME, Property.DESCRIPTION, Property.ADDRESS, Property.COORDINATES),
        selectedUuid = selected.uuid.toString()
    )
}

@PreviewLightDark
@Composable
private fun BuildingListPickerPreview() = Preview {
    val checked = Building(name = "Headquarters")
    BuildingList(
        items = persistentListOf(
            BuildingItem(building = checked),
            BuildingItem(building = Building(name = "Warehouse"))
        ),
        visibleProperties = persistentSetOf(Property.NAME),
        checkedUuids = persistentSetOf(checked.uuid)
    )
}
