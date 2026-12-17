package com.app.builder.ui.feature.translation

import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.ImmutableSet
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableSet
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.PreviewLightDark
import androidx.compose.ui.unit.dp
import com.app.builder.domain.translation.Translation
import com.app.builder.domain.translation.Translation.Property
import com.app.builder.ui.LocalTypography
import com.app.builder.ui.Preview
import com.app.builder.ui.component.list.EntityRow
import com.app.builder.ui.core.list.LazyColumn
import com.app.builder.ui.core.progress.ProgressIndicator
import com.app.builder.ui.core.text.Input
import com.app.builder.ui.core.text.Text

/**
 * Translation list, showing on each row only the properties in [visibleProperties], whose values are shown in inputs when [enabled].
 *
 * @param modifier The [Modifier] to be applied to the root layout.
 * @param items An [ImmutableList] of [TranslationItem]s.
 * @param visibleProperties The translation properties shown on each row.
 * @param enabled Whether the user can edit the values.
 * @param onValueChange Callback invoked with the edited item and value when the user makes a change.
 */
@Composable
fun TranslationList(
    modifier: Modifier = Modifier,
    items: ImmutableList<TranslationItem> = persistentListOf(),
    visibleProperties: ImmutableSet<Property> = Property.entries.toImmutableSet(),
    enabled: Boolean = false,
    onValueChange: (TranslationItem, String) -> Unit = { _, _ -> }
) {
    LazyColumn(
        modifier = modifier
            .testTag(tag = "translation_list")
            .fillMaxSize(),
        horizontalAlignment = Alignment.Start,
    ) {
        itemsIndexed(items = items, key = { _, item -> item.translation.key }) { index, item ->
            if (enabled) EditableTranslationRow(
                modifier = Modifier.testTag(tag = "translation_row_$index"),
                index = index,
                item = item,
                visibleProperties = visibleProperties,
                onValueChange = { onValueChange(item, it) }
            ) else EntityRow(
                modifier = Modifier.testTag(tag = "translation_row_$index"),
                headline = item.translation.key.takeIf { Property.KEY in visibleProperties },
                headlineOverflow = TextOverflow.MiddleEllipsis,
                supporting = item.translation.value.takeIf { Property.VALUE in visibleProperties },
            )
        }
    }
}

/**
 * A translation row showing the key above an input holding the value, each only when it is in [visibleProperties], with a progress indicator at the end of the input while the item is pending.
 *
 * @param modifier The [Modifier] to be applied to the row's layout.
 * @param index The position of the row in the list, used in the test tag of its input.
 * @param item The translation shown by the row.
 * @param visibleProperties The translation properties shown on the row.
 * @param onValueChange Callback invoked with the new value on every change to the input.
 */
@Composable
private fun EditableTranslationRow(
    modifier: Modifier = Modifier,
    index: Int,
    item: TranslationItem,
    visibleProperties: ImmutableSet<Property>,
    onValueChange: (String) -> Unit
) {
    val typography = LocalTypography.current

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(space = 4.dp)
    ) {
        if (Property.KEY in visibleProperties) {
            Text(
                text = item.translation.key,
                textAlign = TextAlign.Start,
                maxLines = 1,
                overflow = TextOverflow.MiddleEllipsis,
                style = typography.bodyLarge
            )
        }
        if (Property.VALUE in visibleProperties) {
            Input(
                modifier = Modifier
                    .testTag(tag = "translation_value_$index")
                    .fillMaxWidth(),
                value = item.translation.value,
                onValueChange = onValueChange,
                trailingIcon = if (item.pending) {
                    { ProgressIndicator(modifier = Modifier.size(size = 16.dp)) }
                } else null
            )
        }
    }
}

@PreviewLightDark
@Composable
private fun TranslationListPreview() = Preview {
    TranslationList(
        items = persistentListOf(
            TranslationItem(translation = Translation(languageIso = "en", key = "login_app_name", value = "App Builder")),
            TranslationItem(translation = Translation(languageIso = "en", key = "login_submit", value = "Login"))
        )
    )
}

@PreviewLightDark
@Composable
private fun TranslationListEnabledPreview() = Preview {
    TranslationList(
        enabled = true,
        items = persistentListOf(
            TranslationItem(translation = Translation(languageIso = "en", key = "login_app_name", value = "App Builder")),
            TranslationItem(translation = Translation(languageIso = "en", key = "login_submit", value = "Login"), pending = true)
        )
    )
}
