package com.app.builder.ui.feature.material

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
import com.app.builder.domain.material.Material
import com.app.builder.domain.material.Material.Property
import com.app.builder.ui.Preview
import com.app.builder.ui.component.list.EntityRow
import com.app.builder.ui.component.list.ScrollToItem
import com.app.builder.ui.core.list.LazyColumn
import com.app.builder.ui.getDateTime

/**
 * Material list, showing on each row only the properties in [visibleProperties].
 *
 * @param modifier The [Modifier] to be applied to the root layout.
 * @param items An [ImmutableList] of [MaterialItem]s.
 * @param visibleProperties The material properties shown on each row.
 * @param selectedUuid UUID of the material that is currently open, shown as selected, or `null` for none.
 * @param checkedUuids UUIDs of the materials ticked in a picker, or `null` outside a picker, where rows have no checkbox.
 * @param scrollToUuid UUID of the item the list scrolls to when it is not fully visible, or `null` for none.
 * @param onClick A callback invoked when an item is selected by the user.
 */
@Composable
fun MaterialList(
    modifier: Modifier = Modifier,
    items: ImmutableList<MaterialItem> = persistentListOf(),
    visibleProperties: ImmutableSet<Property> = Property.entries.toImmutableSet(),
    selectedUuid: String? = null,
    checkedUuids: ImmutableSet<Uuid>? = null,
    scrollToUuid: String? = null,
    onClick: (MaterialItem) -> Unit = {}
) {
    val state = rememberLazyListState()
    ScrollToItem(state = state, items = items, key = scrollToUuid) { it.material.uuid.toString() }

    LazyColumn(
        modifier = modifier
            .testTag(tag = "material_list")
            .fillMaxSize(),
        state = state,
        horizontalAlignment = Alignment.Start,
    ) {
        itemsIndexed(items = items, key = { _, item -> item.material.uuid.toString() }) { index, item ->
            val material = item.material
            val uuid = material.uuid.toString()
            EntityRow(
                modifier = Modifier
                    .testTag(tag = "material_row_$index")
                    .clickable { onClick(item) },
                selected = uuid == selectedUuid,
                deleted = material.deletedAt != null,
                checked = checkedUuids?.contains(element = material.uuid),
                headline = material.name.takeIf { Property.NAME in visibleProperties },
                supporting = material.description.takeIf { Property.DESCRIPTION in visibleProperties },
                metadata = listOf(
                    uuid.takeIf { Property.UUID in visibleProperties },
                    material.createdAt.takeIf { Property.CREATED_AT in visibleProperties }?.let { getDateTime(utc = it.toString()) },
                    material.modifiedAt.takeIf { Property.MODIFIED_AT in visibleProperties }?.let { getDateTime(utc = it.toString()) },
                    material.deletedAt?.takeIf { Property.DELETED_AT in visibleProperties }?.let { getDateTime(utc = it.toString()) },
                )
            )
        }
    }
}

@PreviewLightDark
@Composable
private fun MaterialListPreview() = Preview {
    val selected = Material(name = "Cement", description = "25 kg bags")
    MaterialList(
        items = persistentListOf(
            MaterialItem(material = Material(name = "Copper Cable")),
            MaterialItem(material = selected),
            MaterialItem(material = Material(name = "Gone", deletedAt = Instant.parse(input = "2026-11-09T10:00:00Z")))
        ),
        visibleProperties = persistentSetOf(Property.NAME, Property.DESCRIPTION),
        selectedUuid = selected.uuid.toString()
    )
}

@PreviewLightDark
@Composable
private fun MaterialListPickerPreview() = Preview {
    val checked = Material(name = "Copper Cable")
    MaterialList(
        items = persistentListOf(
            MaterialItem(material = checked),
            MaterialItem(material = Material(name = "Cement"))
        ),
        visibleProperties = persistentSetOf(Property.NAME),
        checkedUuids = persistentSetOf(checked.uuid)
    )
}
