package com.app.builder.ui.feature.timepunch

import kotlin.time.Instant
import kotlin.uuid.Uuid
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.ImmutableSet
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.persistentSetOf
import kotlinx.collections.immutable.toImmutableSet
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Nfc
import androidx.compose.material.icons.filled.TouchApp
import androidx.compose.material.icons.filled.Warning
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.tooling.preview.PreviewLightDark
import androidx.compose.ui.unit.dp
import com.app.builder.core.security.uuid
import com.app.builder.domain.timepunch.TimePunch
import com.app.builder.domain.timepunch.TimePunch.Property
import com.app.builder.ui.Preview
import com.app.builder.ui.component.list.EntityRow
import com.app.builder.ui.component.list.ScrollToItem
import com.app.builder.ui.core.image.Icon
import com.app.builder.ui.core.list.LazyColumn
import com.app.builder.ui.getDateTime
import com.app.builder.ui.getTranslation

/**
 * Time punch list, showing on each row only the properties in [visibleProperties]. The warning of a time punch is shown as an icon at the end of its row.
 *
 * @param modifier The [Modifier] to be applied to the root layout.
 * @param items An [ImmutableList] of [TimePunchItem]s.
 * @param visibleProperties The time punch properties shown on each row.
 * @param selectedUuid UUID of the time punch that is currently open, shown as selected, or `null` for none.
 * @param checkedUuids UUIDs of the time punches ticked in a picker, or `null` outside a picker, where rows have no checkbox.
 * @param scrollToUuid UUID of the item the list scrolls to when it is not fully visible, or `null` for none.
 * @param contentPadding The padding around the rows, scrolled along with them.
 * @param onClick A callback invoked when an item is selected by the user.
 */
@Composable
fun TimePunchList(
    modifier: Modifier = Modifier,
    items: ImmutableList<TimePunchItem> = persistentListOf(),
    visibleProperties: ImmutableSet<Property> = Property.entries.toImmutableSet(),
    selectedUuid: String? = null,
    checkedUuids: ImmutableSet<Uuid>? = null,
    scrollToUuid: String? = null,
    contentPadding: PaddingValues = PaddingValues(all = 0.dp),
    onClick: (TimePunchItem) -> Unit = {}
) {
    val state = rememberLazyListState()
    ScrollToItem(state = state, items = items, key = scrollToUuid) { it.timePunch.uuid.toString() }

    LazyColumn(
        modifier = modifier
            .testTag(tag = "time_punch_list")
            .fillMaxSize(),
        state = state,
        contentPadding = contentPadding,
        horizontalAlignment = Alignment.Start,
    ) {
        itemsIndexed(items = items, key = { _, item -> item.timePunch.uuid.toString() }) { index, item ->
            val timePunch = item.timePunch
            val uuid = timePunch.uuid.toString()
            EntityRow(
                modifier = Modifier
                    .testTag(tag = "time_punch_row_$index")
                    .clickable { onClick(item) },
                selected = uuid == selectedUuid,
                deleted = timePunch.deletedAt != null,
                checked = checkedUuids?.contains(element = timePunch.uuid),
                headline = timePunch.time.takeIf { Property.TIME in visibleProperties }?.let { getDateTime(utc = it.toString()) },
                supporting = item.userName.takeIf { Property.USER_NAME in visibleProperties },
                metadata = listOf(
                    uuid.takeIf { Property.UUID in visibleProperties },
                    timePunch.userUuid.takeIf { Property.USER_UUID in visibleProperties }?.toString(),
                    timePunch.deviceLocationUuid?.takeIf { Property.DEVICE_LOCATION_UUID in visibleProperties }?.toString(),
                    timePunch.createdAt.takeIf { Property.CREATED_AT in visibleProperties }?.let { getDateTime(utc = it.toString()) },
                    timePunch.modifiedAt.takeIf { Property.MODIFIED_AT in visibleProperties }?.let { getDateTime(utc = it.toString()) },
                    timePunch.deletedAt?.takeIf { Property.DELETED_AT in visibleProperties }?.let { getDateTime(utc = it.toString()) },
                ),
                leadingContent = if (Property.SOURCE in visibleProperties) {
                    { Icon(imageVector = if (timePunch.source == TimePunch.Source.NFC) Icons.Default.Nfc else Icons.Default.TouchApp) }
                } else null,
                trailingContent = timePunch.warning?.takeIf { Property.WARNING in visibleProperties }?.let { warning ->
                    { Icon(modifier = Modifier.testTag(tag = "time_punch_warning_$index"), imageVector = Icons.Default.Warning, contentDescription = getTranslation(key = warning.translationKey)) }
                }
            )
        }
    }
}

@PreviewLightDark
@Composable
private fun TimePunchListPreview() = Preview {
    val userUuid = uuid()
    val selected = TimePunch(userUuid = userUuid, time = Instant.parse(input = "2026-11-09T18:00:00Z"), source = TimePunch.Source.NFC)
    TimePunchList(
        items = persistentListOf(
            TimePunchItem(
                timePunch = TimePunch(userUuid = userUuid, time = Instant.parse(input = "2026-11-09T09:00:00Z")),
                userName = "Vitor Ribeiro"
            ),
            TimePunchItem(
                timePunch = selected,
                userName = "Vitor Ribeiro"
            ),
            TimePunchItem(
                timePunch = TimePunch(
                    userUuid = uuid(),
                    time = Instant.parse(input = "2026-11-10T09:00:00Z"),
                    deletedAt = Instant.parse(input = "2026-11-10T10:00:00Z")
                ),
                userName = "Jane Doe"
            )
        ),
        visibleProperties = persistentSetOf(Property.USER_NAME, Property.TIME, Property.SOURCE),
        selectedUuid = selected.uuid.toString()
    )
}

@PreviewLightDark
@Composable
private fun TimePunchListPickerPreview() = Preview {
    val userUuid = uuid()
    val checked = TimePunch(userUuid = userUuid, time = Instant.parse(input = "2026-11-09T09:00:00Z"))
    TimePunchList(
        items = persistentListOf(
            TimePunchItem(timePunch = checked, userName = "Vitor Ribeiro"),
            TimePunchItem(timePunch = TimePunch(userUuid = userUuid, time = Instant.parse(input = "2026-11-09T18:00:00Z")), userName = "Vitor Ribeiro")
        ),
        visibleProperties = persistentSetOf(Property.USER_NAME, Property.TIME),
        checkedUuids = persistentSetOf(checked.uuid)
    )
}
