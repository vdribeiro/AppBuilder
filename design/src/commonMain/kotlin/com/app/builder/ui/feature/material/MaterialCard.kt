package com.app.builder.ui.feature.material

import kotlin.time.Instant
import kotlinx.collections.immutable.persistentListOf
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.PreviewLightDark
import androidx.compose.ui.unit.dp
import com.app.builder.domain.material.Material
import com.app.builder.ui.InjectTranslations
import com.app.builder.ui.Preview
import com.app.builder.ui.component.field.LinkSection
import com.app.builder.ui.component.field.MetadataSection
import com.app.builder.ui.component.field.TextField
import com.app.builder.ui.core.card.Card
import com.app.builder.ui.getDateTime

/**
 * A material card, showing every property of the material, or none while [item] is `null`.
 *
 * @param modifier The [Modifier] to be applied to the root layout.
 * @param item The material to show, or `null` while it's still loading.
 * @param enabled Whether the material's properties can be edited.
 * @param onNameChange Callback for when the name changes.
 * @param onDescriptionChange Callback for when the description changes.
 * @param links A slot rendered above the metadata, typically a [LinkSection].
 */
@Composable
fun MaterialCard(
    modifier: Modifier = Modifier,
    item: MaterialItem? = null,
    enabled: Boolean = false,
    onNameChange: (String) -> Unit = {},
    onDescriptionChange: (String) -> Unit = {},
    links: @Composable () -> Unit = {},
) {
    val material = item?.material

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
            if (material != null) {
                TextField(
                    label = "material_name",
                    value = material.name,
                    editing = enabled,
                    onValueChange = onNameChange
                )
                TextField(
                    label = "material_description",
                    value = material.description,
                    editing = enabled,
                    onValueChange = onDescriptionChange,
                    maxLines = Int.MAX_VALUE
                )
            }
            links()
            MetadataSection(
                entries = persistentListOf(
                    "material_uuid" to material?.uuid?.toString(),
                    "material_created_at" to material?.createdAt?.let { getDateTime(utc = it.toString()) },
                    "material_modified_at" to material?.modifiedAt?.let { getDateTime(utc = it.toString()) },
                    "material_deleted_at" to material?.deletedAt?.let { getDateTime(utc = it.toString()) },
                )
            )
        }
    }
}

@PreviewLightDark
@Composable
private fun MaterialCardPreview() = Preview {
    InjectTranslations(
        translations = mapOf(
            "material_name" to "Name",
            "material_description" to "Description",
            "material_modified_at" to "Modified At",
        )
    )
    Column(verticalArrangement = Arrangement.spacedBy(space = 8.dp)) {
        MaterialCard(
            item = MaterialItem(material = Material(modifiedAt = Instant.parse(input = "2026-11-09T10:00:00Z"), name = "Copper Cable", description = "2.5 mm² single core")),
            enabled = false
        )
        MaterialCard(
            item = MaterialItem(material = Material(name = "Copper Cable", description = "2.5 mm² single core")),
            enabled = true
        )
    }
}

@PreviewLightDark
@Composable
private fun MaterialCardLoadingPreview() = Preview {
    MaterialCard()
}
