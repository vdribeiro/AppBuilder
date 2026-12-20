package com.app.builder.ui.feature.registry

import kotlin.time.Instant
import kotlin.uuid.Uuid
import kotlinx.collections.immutable.persistentListOf
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.PreviewLightDark
import androidx.compose.ui.unit.dp
import com.app.builder.core.platform.OS
import com.app.builder.domain.EntityType
import com.app.builder.domain.registry.Registry
import com.app.builder.ui.InjectTranslations
import com.app.builder.ui.Preview
import com.app.builder.ui.component.field.FieldValue
import com.app.builder.ui.component.field.MetadataSection
import com.app.builder.ui.component.field.Section
import com.app.builder.ui.core.card.Card
import com.app.builder.ui.getDateTime
import com.app.builder.ui.getTranslation

/**
 * A read-only registry card, or an empty card while [item] is `null`.
 * It shows the action, the entity type, the item, the user name, the times the request was made and sent, the device, and the application version, those with a value,
 * followed by a "Data" section with the payload, which starts collapsed and is left out without a payload, and the metadata with the request, entity, user and device UUIDs.
 *
 * @param modifier The [Modifier] to be applied to the root layout.
 * @param item The registry to show, or `null` while it's still loading.
 */
@Composable
fun RegistryCard(
    modifier: Modifier = Modifier,
    item: RegistryItem? = null,
) {
    val registry = item?.registry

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
            if (registry == null) return@Column
            listOf(
                "registry_request_type" to getTranslation(key = item.actionKey),
                "registry_entity_type" to registry.entityType?.let { getTranslation(key = it.registryTranslationKey) },
                "registry_item" to (item.itemName ?: item.itemTime?.let { getDateTime(utc = it.toString()) }),
                "registry_user_name" to item.userName,
                "registry_request_utc" to getDateTime(utc = registry.requestUtc.toString()),
                "registry_request_sent_utc" to getDateTime(utc = registry.requestSentUtc.toString()),
                "registry_device" to item.device,
                "registry_app_version" to registry.appVersion.takeIf { it.isNotEmpty() },
            ).forEach { [label, value] -> if (value != null) FieldValue(label = label, value = value) }
            item.payload?.let { payload ->
                Section(label = "registry_payload", expanded = false) {
                    FieldValue(value = payload)
                }
            }
            MetadataSection(
                entries = persistentListOf(
                    "registry_request_uuid" to registry.requestUuid.toString(),
                    "registry_entity_uuid" to registry.entityUuid?.toString(),
                    "registry_user_uuid" to registry.userUuid.toString(),
                    "registry_device_uuid" to registry.deviceUuid.toString(),
                )
            )
        }
    }
}

/** The translation key of the entity type's name in the registry and in the jobs. */
val EntityType.registryTranslationKey: String
    get() = when (this) {
        EntityType.CLIENT_FLAG -> "registry_entity_type_client_flag"
        EntityType.CLIENT_CONFIG -> "registry_entity_type_client_config"
        EntityType.SERVER_FLAG -> "registry_entity_type_server_flag"
        EntityType.SERVER_CONFIG -> "registry_entity_type_server_config"
        EntityType.REGISTRY -> "registry_entity_type_registry"
        EntityType.NOTIFICATION -> "registry_entity_type_notification"
        EntityType.TRANSLATION -> "registry_entity_type_translation"
        EntityType.ACCOUNT -> "registry_entity_type_account"
        EntityType.ROLE -> "registry_entity_type_role"
        EntityType.USER -> "registry_entity_type_user"
        EntityType.DEVICE_LOCATION -> "registry_entity_type_device_location"
        EntityType.REGISTERED_CODE -> "registry_entity_type_registered_code"
        EntityType.TASK -> "registry_entity_type_task"
        EntityType.TIME_PUNCH -> "registry_entity_type_time_punch"
        EntityType.FILE -> "registry_entity_type_file"
        EntityType.EQUIPMENT -> "registry_entity_type_equipment"
        EntityType.BUILDING -> "registry_entity_type_building"
        EntityType.BUILDING_EQUIPMENT -> "registry_entity_type_building_equipment"
        EntityType.MATERIAL -> "registry_entity_type_material"
        EntityType.BUILDING_MATERIAL -> "registry_entity_type_building_material"
        EntityType.BUILDING_USER -> "registry_entity_type_building_user"
        EntityType.EQUIPMENT_USER -> "registry_entity_type_equipment_user"
    }

@PreviewLightDark
@Composable
private fun RegistryCardPreview() = Preview {
    InjectTranslations(
        translations = mapOf(
            "registry_request_type" to "Action",
            "registry_request_type_post" to "Saved",
            "registry_request_type_get" to "Viewed",
            "registry_entity_type" to "Entity Type",
            "registry_entity_type_task" to "Task",
            "registry_entity_type_user" to "User",
            "registry_item" to "Item",
            "registry_request_utc" to "Made At",
            "registry_device" to "Device",
            "registry_app_version" to "App Version",
            "registry_payload" to "Data",
            "section_metadata" to "Metadata",
        )
    )
    val registry = Registry(
        requestUuid = Uuid.random(),
        requestType = "POST",
        requestUtc = Instant.parse(input = "2026-10-30T10:00:00Z"),
        requestSentUtc = Instant.parse(input = "2026-10-30T10:00:05Z"),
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
    Column(verticalArrangement = Arrangement.spacedBy(space = 8.dp)) {
        RegistryCard(item = RegistryItem(registry = registry, userName = "Jane", itemName = "Fix the door", payload = "{\n    \"title\": \"Fix the door\"\n}", device = "Google Pixel Android 16"))
        RegistryCard(item = RegistryItem(registry = registry.copy(requestType = "GET", entityType = EntityType.USER, entityUuid = null, payload = null), device = "Google Pixel Android 16"))
    }
}

@PreviewLightDark
@Composable
private fun RegistryCardLoadingPreview() = Preview {
    RegistryCard()
}
