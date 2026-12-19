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
 * It shows the action, the entity type, the entity name, the user name, the times the request was made and sent,
 * the device as its brand, model, operating system and operating system version on one line, and the application version, those with a value,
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
                "registry_request_type" to getTranslation(key = "registry_request_type_${item.action.lowercase()}", default = item.action),
                "registry_entity_type" to registry.entityType?.let { getTranslation(key = "registry_entity_type_${it.name.lowercase()}", default = it.name) },
                "registry_entity_name" to item.entityName,
                "registry_user_name" to item.userName,
                "registry_request_utc" to getDateTime(utc = registry.requestUtc.toString()),
                "registry_request_sent_utc" to getDateTime(utc = registry.requestSentUtc.toString()),
                "registry_device" to listOf(registry.brand, registry.model, registry.os.toString(), registry.osVersion)
                    .filter { it.isNotEmpty() }
                    .joinToString(separator = " ")
                    .takeIf { it.isNotEmpty() },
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
            "registry_entity_name" to "Entity Name",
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
        RegistryCard(item = RegistryItem(registry = registry, userName = "Jane", entityName = "Fix the door", payload = "{\n    \"title\": \"Fix the door\"\n}"))
        RegistryCard(item = RegistryItem(registry = registry.copy(requestType = "GET", entityType = EntityType.USER, entityUuid = null, payload = null)))
    }
}

@PreviewLightDark
@Composable
private fun RegistryCardLoadingPreview() = Preview {
    RegistryCard()
}
