package com.app.builder.ui.component.field

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.tooling.preview.PreviewLightDark
import androidx.compose.ui.unit.dp
import com.app.builder.ui.InjectTranslations
import com.app.builder.ui.LocalTypography
import com.app.builder.ui.Preview
import com.app.builder.ui.core.button.Button
import com.app.builder.ui.core.button.ButtonStyle
import com.app.builder.ui.core.divider.Divider
import com.app.builder.ui.core.image.Icon
import com.app.builder.ui.core.text.Text
import com.app.builder.ui.getTranslation

/**
 * A group of fields set apart below a divider, under a header row with its [label] at the start and a button at the end.
 * Clicking the header row or its button expands or collapses [content].
 * A section that is not [collapsible] has no button and always shows [content].
 *
 * @param modifier The [Modifier] to be applied to the root layout.
 * @param label The label of the section, translated. Its key is the test tag of this section, and the prefix of the test tags of its header row and expand button.
 * @param expanded Whether [content] is shown at first.
 * @param collapsible Whether [content] can be collapsed and expanded.
 * @param content The fields of the section, shown while expanded.
 */
@Composable
internal fun Section(
    modifier: Modifier = Modifier,
    label: String = "",
    expanded: Boolean = true,
    collapsible: Boolean = true,
    content: @Composable ColumnScope.() -> Unit = {},
) {
    val typography = LocalTypography.current
    var isExpanded by rememberSaveable { mutableStateOf(value = expanded) }

    Column(modifier = modifier.testTag(tag = label)) {
        Divider(modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp))
        Row(
            modifier = Modifier
                .testTag(tag = "${label}_header")
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .then(if (collapsible) Modifier.clickable { isExpanded = !isExpanded } else Modifier)
                .padding(start = 16.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                modifier = Modifier.weight(weight = 1f),
                text = getTranslation(key = label),
                maxLines = 1,
                marquee = true,
                style = typography.labelMedium
            )
            if (collapsible) Button(
                modifier = Modifier.testTag(tag = "${label}_expand"),
                style = ButtonStyle.TEXT,
                content = {
                    Icon(
                        imageVector = if (isExpanded) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                        contentDescription = getTranslation(key = if (isExpanded) "section_collapse" else "section_expand")
                    )
                },
                onClick = { isExpanded = !isExpanded }
            )
        }
        if (isExpanded || !collapsible) content()
    }
}

@PreviewLightDark
@Composable
private fun SectionPreview() = Preview {
    InjectTranslations(
        translations = mapOf(
            "building_equipments" to "Equipment",
            "section_metadata" to "Metadata",
            "user_account" to "Account",
        )
    )
    Column {
        Section(label = "building_equipments") {
            FieldValue(value = "Air Compressor")
        }
        Section(label = "section_metadata", expanded = false) {
            FieldValue(label = "UUID", value = "6f1c2a8e-0b7d-4c2e-9a51-3f0e6d4b8c21")
        }
        Section(label = "user_account", collapsible = false) {
            FieldValue(value = "vribeiro")
        }
    }
}
