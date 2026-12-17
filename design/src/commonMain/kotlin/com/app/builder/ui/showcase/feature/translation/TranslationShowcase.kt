package com.app.builder.ui.showcase.feature.translation

import kotlinx.collections.immutable.PersistentList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toPersistentList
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
import com.app.builder.domain.translation.Translation
import com.app.builder.ui.Preview
import com.app.builder.ui.feature.translation.TranslationItem
import com.app.builder.ui.feature.translation.TranslationList
import com.app.builder.ui.showcase.ShowcaseSection

/** Displays the translation list read-only and editable. */
@Composable
fun TranslationShowcase() {
    Column(
        modifier = Modifier.padding(all = 16.dp),
        verticalArrangement = Arrangement.spacedBy(space = 32.dp),
    ) {
        ShowcaseSection(title = "Translation list") { TranslationListPreview() }
        ShowcaseSection(title = "Editable translation list") { TranslationListEditablePreview() }
    }
}

/** Displays a read-only translation list. */
@Composable
private fun TranslationListPreview() {
    val items = remember { sampleTranslationItems() }
    TranslationList(
        modifier = Modifier.height(height = 240.dp),
        items = items
    )
}

/** Displays an editable translation list with one pending row, where typing changes the translation's value. */
@Composable
private fun TranslationListEditablePreview() {
    var items by remember { mutableStateOf<PersistentList<TranslationItem>>(value = sampleTranslationItems()) }
    TranslationList(
        modifier = Modifier.height(height = 240.dp),
        items = items,
        enabled = true,
        onValueChange = { item, value ->
            items = items.map {
                if (it.translation.key == item.translation.key) it.copy(translation = it.translation.copy(value = value)) else it
            }.toPersistentList()
        }
    )
}

/**
 * Builds sample English translations, the last one pending.
 *
 * @return The sample translation items.
 */
private fun sampleTranslationItems(): PersistentList<TranslationItem> = persistentListOf(
    TranslationItem(translation = Translation(languageIso = "en", key = "login_app_name", value = "App Builder")),
    TranslationItem(translation = Translation(languageIso = "en", key = "login_submit", value = "Login")),
    TranslationItem(translation = Translation(languageIso = "en", key = "time_punch_time", value = "Date and time")),
    TranslationItem(translation = Translation(languageIso = "en", key = "push_send", value = "Send"), pending = true),
)

/** Previews the translation showcase in light and dark themes. */
@PreviewLightDark
@Composable
private fun TranslationShowcasePreview() = Preview {
    TranslationShowcase()
}
