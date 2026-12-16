package com.app.builder.ui.component.field

import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.PreviewLightDark
import com.app.builder.ui.InjectTranslations
import com.app.builder.ui.Preview
import com.app.builder.ui.getDateTime

/**
 * The read-only data in a [Section] that starts collapsed.
 *
 * @param modifier The [Modifier] to be applied to the root layout.
 * @param entries Pairs of label, translated, and value, shown as given, where the entries with a `null` value are hidden.
 */
@Composable
fun MetadataSection(
    modifier: Modifier = Modifier,
    entries: ImmutableList<Pair<String, String?>> = persistentListOf(),
) {
    val visible = entries.filter { it.second != null }
    if (visible.isEmpty()) return

    Section(modifier = modifier, label = "section_metadata", expanded = false) {
        visible.forEach { [label, value] ->
            FieldValue(label = label, value = value, maxLines = 1, overflow = TextOverflow.MiddleEllipsis)
        }
    }
}

@PreviewLightDark
@Composable
private fun MetadataSectionPreview() = Preview {
    InjectTranslations(translations = mapOf("section_metadata" to "Metadata"))
    MetadataSection(
        entries = persistentListOf(
            "UUID" to "6f1c2a8e-0b7d-4c2e-9a51-3f0e6d4b8c21",
            "Modified At" to getDateTime(utc = "2026-11-09T10:00:00Z"),
            "Deleted At" to null,
        )
    )
}
