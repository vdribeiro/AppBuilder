package com.app.builder.ui.component.field

import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.tooling.preview.PreviewLightDark
import androidx.compose.ui.unit.dp
import com.app.builder.core.security.uuid
import com.app.builder.ui.DELETED_ALPHA
import com.app.builder.ui.InjectTranslations
import com.app.builder.ui.LocalTypography
import com.app.builder.ui.Preview
import com.app.builder.ui.core.button.Button
import com.app.builder.ui.core.image.Icon
import com.app.builder.ui.core.text.Input
import com.app.builder.ui.core.text.Text
import com.app.builder.ui.getTranslation

/** A value a link carries besides the linked entity. */
@Stable
sealed interface LinkExtra {

    /**
     * A number, edited as text.
     *
     * @property value The number as text.
     * @property error Whether [value] is invalid.
     */
    data class Number(
        val value: String = "",
        val error: Boolean = false,
    ): LinkExtra
}

/**
 * An entity linked to the one being shown.
 *
 * @property uuid A unique identifier of the linked entity. Defaults to a random UUID.
 * @property name The name of the linked entity, shown as given.
 * @property deleted Whether the linked entity is deleted, which dims its row.
 * @property extra The value the link carries, or `null` when it carries none.
 * @property locked Whether the link cannot be changed, which hides its remove button and keeps its [extra] read-only while editing.
 */
@Stable
data class LinkItem(
    val uuid: String = uuid().toString(),
    val name: String = "",
    val deleted: Boolean = false,
    val extra: LinkExtra? = null,
    val locked: Boolean = false,
)

/**
 * The entities linked to the one being shown, in a [Section] that starts expanded, and stays expanded when not [collapsible].
 * While [editing], each linked entity that is not [LinkItem.locked] shows a remove button, and a link button calls [onLinkClick].
 * A linked entity with a [LinkItem.extra] shows it after its name, editable while [editing] unless it is [LinkItem.locked].
 *
 * @param modifier The [Modifier] to be applied to the root layout.
 * @param label The label of the section, translated. Its key is the test tag of this section, and the prefix of the test tags of its header row, expand button and rows.
 * @param items The linked entities.
 * @param editing Whether linked entities can be added and removed.
 * @param collapsible Whether the linked entities can be collapsed and expanded.
 * @param linkLabel The label of the link button, translated.
 * @param onLinkClick Callback for when the link button is clicked, or `null` to hide it.
 * @param onRemove Callback for when a linked entity is removed.
 * @param onExtraChange Callback for when the [LinkItem.extra] of a linked entity changes, with the new value.
 * @param onClick Callback for when a linked entity is selected while not [editing], or `null` when they are not selectable.
 */
@Composable
fun LinkSection(
    modifier: Modifier = Modifier,
    label: String = "",
    items: ImmutableList<LinkItem> = persistentListOf(),
    editing: Boolean = false,
    collapsible: Boolean = true,
    linkLabel: String = "",
    onLinkClick: (() -> Unit)? = null,
    onRemove: (LinkItem) -> Unit = {},
    onExtraChange: (LinkItem, LinkExtra) -> Unit = { _, _ -> },
    onClick: ((LinkItem) -> Unit)? = null,
) {
    val typography = LocalTypography.current

    Section(modifier = modifier, label = label, collapsible = collapsible) {
        if (items.isEmpty()) FieldValue(value = null)
        items.forEach { item ->
            Row(
                modifier = Modifier
                    .testTag(tag = "${label}_${item.uuid}")
                    .alpha(alpha = if (item.deleted) DELETED_ALPHA else 1f)
                    .fillMaxWidth()
                    .then(if (!editing && onClick != null) Modifier.clickable { onClick(item) } else Modifier)
                    .padding(start = 16.dp, end = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    modifier = Modifier
                        .weight(weight = 1f)
                        .padding(vertical = 12.dp),
                    text = item.name,
                    style = typography.bodyLarge
                )
                when (val extra = item.extra) {
                    is LinkExtra.Number -> if (editing && !item.locked) Input(
                        modifier = Modifier
                            .testTag(tag = "${label}_extra_${item.uuid}")
                            .width(width = 96.dp)
                            .padding(vertical = 4.dp),
                        value = extra.value,
                        onValueChange = { onExtraChange(item, extra.copy(value = it)) },
                        maxLines = 1,
                        keyboardType = KeyboardType.Number,
                        isError = extra.error
                    ) else Text(
                        modifier = Modifier
                            .testTag(tag = "${label}_extra_${item.uuid}")
                            .padding(start = 8.dp, end = 12.dp),
                        text = extra.value,
                        style = typography.bodyLarge
                    )

                    null -> Unit
                }
                if (editing && !item.locked) Button(
                    modifier = Modifier.testTag(tag = "${label}_remove_${item.uuid}"),
                    content = { Icon(imageVector = Icons.Filled.Close, contentDescription = "remove") },
                    onClick = { onRemove(item) }
                )
            }
        }
        if (editing && onLinkClick != null) Button(
            modifier = Modifier
                .testTag(tag = "${label}_link")
                .padding(horizontal = 16.dp, vertical = 4.dp),
            text = getTranslation(key = linkLabel),
            content = { Icon(imageVector = Icons.Filled.Add) },
            onClick = { onLinkClick() }
        )
    }
}

@PreviewLightDark
@Composable
private fun LinkSectionPreview() = Preview {
    InjectTranslations(
        translations = mapOf(
            "building_equipments" to "Equipment",
            "building_link_equipments" to "Link equipments",
            "building_materials" to "Materials",
            "building_link_materials" to "Link materials",
        )
    )
    Column {
        LinkSection(
            label = "building_equipments",
            items = persistentListOf(LinkItem(name = "Air Compressor"), LinkItem(name = "Freight Elevator")),
        )
        LinkSection(
            label = "building_equipments",
            items = persistentListOf(LinkItem(name = "Air Compressor")),
            editing = true,
            linkLabel = "building_link_equipments",
            onLinkClick = {},
        )
        LinkSection(label = "building_equipments")
        LinkSection(
            label = "building_equipments",
            items = persistentListOf(LinkItem(name = "Air Compressor"), LinkItem(name = "Old Boiler", deleted = true)),
        )
        LinkSection(
            label = "building_materials",
            items = persistentListOf(LinkItem(name = "Copper Cable", extra = LinkExtra.Number(value = "12")), LinkItem(name = "Cement", extra = LinkExtra.Number(value = "3"))),
        )
        LinkSection(
            label = "building_materials",
            items = persistentListOf(LinkItem(name = "Copper Cable", extra = LinkExtra.Number(value = "12")), LinkItem(name = "Cement", extra = LinkExtra.Number(error = true))),
            editing = true,
            linkLabel = "building_link_materials",
            onLinkClick = {},
        )
    }
}
