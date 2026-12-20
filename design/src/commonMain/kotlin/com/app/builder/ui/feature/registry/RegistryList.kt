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
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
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
            val actionShown = Property.REQUEST_TYPE in visibleProperties
            EntityRow(
                modifier = Modifier
                    .testTag(tag = "registry_row_$index")
                    .clickable { onClick(item) },
                selected = uuid == selectedUuid,
                headline = listOfNotNull(
                    item.userName.takeIf { Property.USER_NAME in visibleProperties },
                    getTranslation(key = item.actionKey).takeIf { actionShown },
                    registry.entityType?.takeIf { Property.ENTITY_TYPE in visibleProperties }?.let { getTranslation(key = it.registryTranslationKey) },
                    (item.itemName ?: item.itemTime?.let { getDateTime(utc = it.toString()) }).takeIf { Property.ITEM in visibleProperties },
                ).joinToString(separator = " "),
                supporting = listOfNotNull(
                    listOfNotNull(
                        item.device.takeIf { Property.DEVICE in visibleProperties },
                        registry.appVersion.takeIf { Property.APP_VERSION in visibleProperties },
                    ).joinToString(separator = " · ").takeIf { it.isNotEmpty() },
                    item.payload.takeIf { Property.PAYLOAD in visibleProperties }
                ).joinToString(separator = "\n"),
                supportingMaxLines = 3,
                metadata = listOf(
                    registry.requestUtc.takeIf { Property.REQUEST_UTC in visibleProperties }?.let { getDateTime(utc = it.toString()) },
                    registry.requestSentUtc.takeIf { Property.REQUEST_SENT_UTC in visibleProperties }?.let { getDateTime(utc = it.toString()) },
                    uuid.takeIf { Property.REQUEST_UUID in visibleProperties },
                    registry.userUuid.toString().takeIf { Property.USER_UUID in visibleProperties },
                    registry.deviceUuid.toString().takeIf { Property.DEVICE_UUID in visibleProperties },
                    registry.entityUuid?.toString().takeIf { Property.ENTITY_UUID in visibleProperties },
                ),
                leadingContent = { Icon(imageVector = (if (actionShown) item.kind else RegistryReportKind.OTHER).icon) }
            )
        }
    }
}

/**
 * A registry item.
 *
 * @property registry The registry.
 * @property userName The name of the user that made the request, or `null` when unknown.
 * @property itemName The name of the entity targeted by the request, or `null` when unknown.
 * @property itemTime The time of the entity targeted by the request, shown in place of a missing [itemName], or `null` when it has none.
 * @property actionKey The translation key of the action shown for the registry.
 * @property kind The kind of the action, which gives its icon.
 * @property payload The request body as shown, or `null` when the registry has none.
 * @property device The device that made the request as its brand, model, operating system and operating system version, or `null` when none is known.
 */
@Immutable
data class RegistryItem(
    val registry: Registry,
    val userName: String? = null,
    val itemName: String? = null,
    val itemTime: Instant? = null,
    val actionKey: String = requestTypeTranslationKey(requestType = registry.requestType),
    val kind: RegistryReportKind = RegistryReportKind.OTHER,
    val payload: String? = registry.payload,
    val device: String? = null,
)

/**
 * The translation key of a request type's label.
 *
 * @param requestType The HTTP method of the request, such as `POST`.
 * @return The translation key of the label.
 */
fun requestTypeTranslationKey(requestType: String): String = "registry_request_type_${requestType.lowercase()}"

@PreviewLightDark
@Composable
private fun RegistryListPreview() = Preview {
    InjectTranslations(
        translations = mapOf(
            "registry_request_type_create" to "Created",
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
            RegistryItem(registry = registry, userName = "Jane", itemName = "Fix the door", actionKey = "registry_request_type_create", kind = RegistryReportKind.CREATED, device = "Google Pixel Android 16"),
            RegistryItem(registry = selected, userName = "Jane", itemName = "Jane", actionKey = "registry_request_type_delete", kind = RegistryReportKind.DELETED, device = "Google Pixel Android 16"),
        ),
        visibleProperties = persistentSetOf(Property.REQUEST_TYPE, Property.ENTITY_TYPE, Property.ITEM, Property.REQUEST_UTC, Property.USER_NAME, Property.DEVICE, Property.PAYLOAD),
        selectedUuid = selected.requestUuid.toString()
    )
}
