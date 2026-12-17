package com.app.builder.ui.showcase.feature.material

import kotlin.time.Instant
import kotlin.uuid.Uuid
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.PersistentSet
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.persistentSetOf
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
import com.app.builder.domain.material.Material
import com.app.builder.ui.Preview
import com.app.builder.ui.feature.material.MaterialCard
import com.app.builder.ui.feature.material.MaterialItem
import com.app.builder.ui.feature.material.MaterialList
import com.app.builder.ui.showcase.ShowcaseSection

/** Displays the material list, the material list as a picker, and the material card read-only and editable. */
@Composable
fun MaterialShowcase() {
    Column(
        modifier = Modifier.padding(all = 16.dp),
        verticalArrangement = Arrangement.spacedBy(space = 32.dp),
    ) {
        ShowcaseSection(title = "List") { MaterialListPreview() }
        ShowcaseSection(title = "Picker list") { MaterialPickerListPreview() }
        ShowcaseSection(title = "Card") { MaterialCardPreview() }
        ShowcaseSection(title = "Editable card") { MaterialEditableCardPreview() }
    }
}

/** Four sample materials, the last one deleted. */
@Composable
private fun rememberMaterialItems(): ImmutableList<MaterialItem> = remember {
    persistentListOf(
        MaterialItem(material = Material(modifiedAt = Instant.parse(input = "2026-11-09T10:00:00Z"), name = "Copper Cable", description = "2.5 mm² single core")),
        MaterialItem(material = Material(modifiedAt = Instant.parse(input = "2026-11-10T14:30:00Z"), name = "Cement", description = "25 kg bags")),
        MaterialItem(material = Material(modifiedAt = Instant.parse(input = "2026-11-11T08:15:00Z"), name = "Plasterboard", description = "12.5 mm, 1200 × 2600 mm")),
        MaterialItem(material = Material(modifiedAt = Instant.parse(input = "2026-11-12T09:00:00Z"), deletedAt = Instant.parse(input = "2026-11-12T09:00:00Z"), name = "Roof Tiles", description = "Discontinued")),
    )
}

/** The material list with every property shown, the second material selected and a click selecting the clicked material. */
@Composable
private fun MaterialListPreview() {
    val items = rememberMaterialItems()
    var selectedUuid by remember { mutableStateOf(value = items[1].material.uuid.toString()) }
    MaterialList(
        modifier = Modifier.height(height = 240.dp),
        items = items,
        selectedUuid = selectedUuid,
        onClick = { selectedUuid = it.material.uuid.toString() }
    )
}

/** The material list as a picker with the first material ticked and a click ticking or unticking the clicked material. */
@Composable
private fun MaterialPickerListPreview() {
    val items = rememberMaterialItems()
    var checkedUuids: PersistentSet<Uuid> by remember { mutableStateOf(value = persistentSetOf(items[0].material.uuid)) }
    MaterialList(
        modifier = Modifier.height(height = 240.dp),
        items = items,
        checkedUuids = checkedUuids,
        onClick = { item ->
            val uuid = item.material.uuid
            checkedUuids = if (uuid in checkedUuids) checkedUuids.removing(element = uuid) else checkedUuids.adding(element = uuid)
        }
    )
}

/** The material card showing a material read-only. */
@Composable
private fun MaterialCardPreview() {
    val item = remember {
        MaterialItem(material = Material(modifiedAt = Instant.parse(input = "2026-11-09T10:00:00Z"), name = "Copper Cable", description = "2.5 mm² single core"))
    }
    MaterialCard(
        item = item,
        enabled = false
    )
}

/** The material card in edit mode, with typed text changing the shown material. */
@Composable
private fun MaterialEditableCardPreview() {
    var item by remember {
        mutableStateOf(value = MaterialItem(material = Material(modifiedAt = Instant.parse(input = "2026-11-10T14:30:00Z"), name = "Cement", description = "25 kg bags")))
    }
    MaterialCard(
        item = item,
        enabled = true,
        onNameChange = { item = item.copy(material = item.material.copy(name = it)) },
        onDescriptionChange = { item = item.copy(material = item.material.copy(description = it)) }
    )
}

/** Previews the material showcase in light and dark themes. */
@PreviewLightDark
@Composable
private fun MaterialShowcasePreview() = Preview {
    MaterialShowcase()
}
