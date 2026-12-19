package com.app.builder.ui.showcase.feature.registry

import kotlin.time.Instant
import kotlinx.collections.immutable.persistentListOf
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
import com.app.builder.core.platform.OS
import com.app.builder.core.security.uuid
import com.app.builder.domain.EntityType
import com.app.builder.domain.registry.Registry
import com.app.builder.ui.Preview
import com.app.builder.ui.feature.registry.RegistryCard
import com.app.builder.ui.feature.registry.RegistryItem
import com.app.builder.ui.feature.registry.RegistryList
import com.app.builder.ui.feature.registry.RegistryReportKind
import com.app.builder.ui.showcase.ShowcaseSection

/** Displays the registry list and the registry card with and without a payload. */
@Composable
fun RegistryShowcase() {
    Column(
        modifier = Modifier.padding(all = 16.dp),
        verticalArrangement = Arrangement.spacedBy(space = 32.dp),
    ) {
        ShowcaseSection(title = "Registry list") { RegistryListPreview() }
        ShowcaseSection(title = "Registry card") { RegistryCardPreview() }
        ShowcaseSection(title = "Registry card without payload") { RegistryCardNoPayloadPreview() }
    }
}

/** Displays a registry list with every property visible, where tapping a row selects it. */
@Composable
private fun RegistryListPreview() {
    val registry = rememberRegistry()
    val items = remember {
        persistentListOf(
            RegistryItem(registry = registry, userName = "Jane Doe", itemName = "Fix the door", device = "Google Pixel Android 16"),
            RegistryItem(
                registry = registry.copy(
                    requestUuid = uuid(),
                    requestType = "GET",
                    requestUtc = Instant.parse(input = "2026-11-09T11:00:00Z"),
                    requestSentUtc = Instant.parse(input = "2026-11-09T11:00:02Z"),
                    os = OS.Ios,
                    osVersion = "26.1",
                    brand = "Apple",
                    model = "iPhone",
                    payload = "{\"title\":\"Fix the front door\"}"
                ),
                userName = "Jane Doe",
                itemName = "Fix the front door",
                device = "Apple iPhone Ios 26.1"
            ),
            RegistryItem(
                registry = registry.copy(
                    requestUuid = uuid(),
                    requestUtc = Instant.parse(input = "2026-11-09T12:00:00Z"),
                    requestSentUtc = Instant.parse(input = "2026-11-09T12:00:01Z"),
                    entityType = EntityType.USER,
                    payload = null
                ),
                userName = "Vitor Ribeiro",
                itemName = "John Smith",
                actionKey = "registry_request_type_delete",
                kind = RegistryReportKind.DELETED,
                device = "Google Pixel Android 16"
            ),
        )
    }
    var selectedUuid by remember { mutableStateOf<String?>(value = null) }
    RegistryList(
        modifier = Modifier.height(height = 240.dp),
        items = items,
        selectedUuid = selectedUuid,
        onClick = { selectedUuid = it.registry.requestUuid.toString() }
    )
}

/** Displays a registry card with an indented multi-line payload. */
@Composable
private fun RegistryCardPreview() {
    val registry = rememberRegistry()
    RegistryCard(
        item = RegistryItem(
            registry = registry,
            userName = "Jane Doe",
            itemName = "Fix the door",
            payload = "{\n    \"title\": \"Fix the door\",\n    \"done\": false\n}",
            device = "Google Pixel Android 16"
        )
    )
}

/** Displays a registry card of a read request without an entity or payload. */
@Composable
private fun RegistryCardNoPayloadPreview() {
    val registry = rememberRegistry()
    RegistryCard(
        item = RegistryItem(
            registry = registry.copy(
                requestType = "GET",
                entityType = EntityType.USER,
                entityUuid = null,
                payload = null
            ),
            userName = "Jane Doe",
            device = "Google Pixel Android 16"
        )
    )
}

/**
 * Remembers a sample registry of a task saved from an Android device, with a JSON payload.
 *
 * @return The sample registry.
 */
@Composable
private fun rememberRegistry() = remember {
    Registry(
        requestUuid = uuid(),
        requestType = "POST",
        requestUtc = Instant.parse(input = "2026-11-09T10:00:00Z"),
        requestSentUtc = Instant.parse(input = "2026-11-09T10:00:05Z"),
        userUuid = uuid(),
        appVersion = "1.0.0",
        os = OS.Android,
        osVersion = "16",
        brand = "Google",
        model = "Pixel",
        deviceUuid = uuid(),
        entityUuid = uuid(),
        entityType = EntityType.TASK,
        payload = "{\"title\":\"Fix the door\",\"done\":false}"
    )
}

/** Previews the registry showcase in light and dark themes. */
@PreviewLightDark
@Composable
private fun RegistryShowcasePreview() = Preview {
    RegistryShowcase()
}
