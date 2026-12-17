package com.app.builder.ui.feature.registry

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
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Save
import androidx.compose.material.icons.outlined.SwapVert
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.tooling.preview.PreviewLightDark
import com.app.builder.core.platform.OS
import com.app.builder.domain.EntityType
import com.app.builder.domain.registry.Registry
import com.app.builder.domain.registry.Registry.Property
import com.app.builder.ui.InjectTranslations
import com.app.builder.ui.Preview
import com.app.builder.ui.component.list.EntityRow
import com.app.builder.ui.component.list.ScrollToItem
import com.app.builder.ui.core.image.Icon
import com.app.builder.ui.core.list.LazyColumn
import com.app.builder.ui.getDateTime
import com.app.builder.ui.getTranslation

/**
 * Registry list, showing on each row only the properties in [visibleProperties].
 * The supporting text of a row is truncated after three lines.
 *
 * @param modifier The [Modifier] to be applied to the root layout.
 * @param items An [ImmutableList] of [RegistryItem]s.
 * @param visibleProperties The registry properties shown on each row.
 * @param selectedUuid Request UUID of the registry that is currently open, shown as selected, or `null` for none.
 * @param scrollToUuid Request UUID of the item the list scrolls to when it is not fully visible, or `null` for none.
 * @param onClick A callback invoked when an item is selected by the user.
 */
@Composable
fun RegistryList(
    modifier: Modifier = Modifier,
    items: ImmutableList<RegistryItem> = persistentListOf(),
    visibleProperties: ImmutableSet<Property> = Property.entries.toImmutableSet(),
    selectedUuid: String? = null,
    scrollToUuid: String? = null,
    onClick: (RegistryItem) -> Unit = {}
) {
    val state = rememberLazyListState()
    ScrollToItem(state = state, items = items, key = scrollToUuid) { it.registry.requestUuid.toString() }

    LazyColumn(
        modifier = modifier
            .testTag(tag = "registry_list")
            .fillMaxSize(),
        state = state,
        horizontalAlignment = Alignment.Start,
    ) {
        itemsIndexed(items = items, key = { _, item -> item.registry.requestUuid.toString() }) { index, item ->
            val registry = item.registry
            val uuid = registry.requestUuid.toString()
            val action = item.action.takeIf { Property.REQUEST_TYPE in visibleProperties }
            EntityRow(
                modifier = Modifier
                    .testTag(tag = "registry_row_$index")
                    .clickable { onClick(item) },
                selected = uuid == selectedUuid,
                headline = listOfNotNull(
                    action?.let { getTranslation(key = "registry_request_type_${it.lowercase()}", default = it) },
                    registry.entityType?.takeIf { Property.ENTITY_TYPE in visibleProperties }?.let { getTranslation(key = "registry_entity_type_${it.name.lowercase()}", default = it.name) },
                ).joinToString(separator = " "),
                supporting = listOfNotNull(
                    listOfNotNull(
                        registry.brand.takeIf { Property.BRAND in visibleProperties },
                        registry.model.takeIf { Property.MODEL in visibleProperties },
                        registry.os.toString().takeIf { Property.OS in visibleProperties },
                        registry.osVersion.takeIf { Property.OS_VERSION in visibleProperties },
                        registry.appVersion.takeIf { Property.APP_VERSION in visibleProperties },
                    ).joinToString(separator = " · ").takeIf { it.isNotEmpty() },
                    item.payload.takeIf { Property.PAYLOAD in visibleProperties }
                ).joinToString(separator = "\n"),
                supportingMaxLines = 3,
                metadata = listOf(
                    registry.requestUtc.takeIf { Property.REQUEST_UTC in visibleProperties }?.let { getDateTime(utc = it.toString()) },
                    registry.requestSentUtc.takeIf { Property.REQUEST_SENT_UTC in visibleProperties }?.let { getDateTime(utc = it.toString()) },
                    item.userName.takeIf { Property.USER_NAME in visibleProperties },
                    uuid.takeIf { Property.REQUEST_UUID in visibleProperties },
                    registry.userUuid.toString().takeIf { Property.USER_UUID in visibleProperties },
                    registry.deviceUuid.toString().takeIf { Property.DEVICE_UUID in visibleProperties },
                    item.entityName.takeIf { Property.ENTITY_NAME in visibleProperties },
                    registry.entityUuid?.toString().takeIf { Property.ENTITY_UUID in visibleProperties },
                ),
                leadingContent = { Icon(imageVector = requestIcon(action = action)) }
            )
        }
    }
}

/**
 * Picks the icon of a request from its action.
 *
 * @param action The action of the request as an HTTP method, or `null` when hidden.
 * @return The icon for saving, editing or deleting, or a generic one for any other method.
 */
private fun requestIcon(action: String?): ImageVector = when (action?.uppercase()) {
    "POST" -> Icons.Outlined.Save
    "PUT", "PATCH" -> Icons.Outlined.Edit
    "DELETE" -> Icons.Outlined.Delete
    else -> Icons.Outlined.SwapVert
}

@PreviewLightDark
@Composable
private fun RegistryListPreview() = Preview {
    InjectTranslations(
        translations = mapOf(
            "registry_request_type_post" to "Saved",
            "registry_request_type_delete" to "Deleted",
            "registry_entity_type_task" to "Task",
            "registry_entity_type_user" to "User",
        )
    )
    val registry = Registry(
        requestUuid = Uuid.random(),
        requestType = "POST",
        requestUtc = Instant.parse(input = "2026-11-09T10:00:00Z"),
        requestSentUtc = Instant.parse(input = "2026-11-09T10:00:05Z"),
        userUuid = Uuid.random(),
        appVersion = "1.0.0",
        os = OS.Android,
        osVersion = "16",
        brand = "Google",
        model = "Pixel",
        deviceUuid = Uuid.random(),
        entityUuid = Uuid.random(),
        entityType = EntityType.TASK,
        payload = "{\"title\":\"Fix the door\"}"
    )
    val selected = registry.copy(requestUuid = Uuid.random(), entityType = EntityType.USER, payload = "{\"name\":\"Jane\"}")
    RegistryList(
        items = persistentListOf(
            RegistryItem(registry = registry, userName = "Jane", entityName = "Fix the door"),
            RegistryItem(registry = selected, userName = "Jane", entityName = "Jane", action = "DELETE"),
        ),
        visibleProperties = persistentSetOf(Property.REQUEST_TYPE, Property.ENTITY_TYPE, Property.ENTITY_NAME, Property.REQUEST_UTC, Property.USER_NAME, Property.OS, Property.PAYLOAD),
        selectedUuid = selected.requestUuid.toString()
    )
}
