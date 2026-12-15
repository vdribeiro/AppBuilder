package com.app.builder.ui.feature.config

import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.tooling.preview.PreviewLightDark
import androidx.compose.ui.unit.dp
import com.app.builder.ui.InjectTranslations
import com.app.builder.ui.LocalTypography
import com.app.builder.ui.Preview
import com.app.builder.ui.component.field.Section
import com.app.builder.ui.core.button.Button
import com.app.builder.ui.core.button.ButtonStyle
import com.app.builder.ui.core.image.Icon
import com.app.builder.ui.core.text.Input
import com.app.builder.ui.core.text.Text
import com.app.builder.ui.getTranslation

/**
 * A group of flag or config entries about one topic.
 *
 * @property name The translation key of the topic. It is the test tag of the group.
 * @property items The entries of the group.
 */
@Stable
data class ConfigGroupItem(
    val name: String,
    val items: ImmutableList<ConfigItem> = persistentListOf(),
)

/**
 * A search field above flag or config entries grouped by topic, each group under a header that expands and collapses it.
 * Shows a message in place of the groups when there are none.
 *
 * @param modifier The [Modifier] to be applied to the root layout.
 * @param search The text of the search field.
 * @param onSearchChange Callback invoked with the edited search text, and with an empty text when the search is cleared.
 * @param groups An [ImmutableList] of [ConfigGroupItem]s, already filtered by [search].
 * @param enabled Whether the user can edit the entries.
 * @param onValueChange Callback invoked with the edited item and value when the user makes a change.
 */
@Composable
fun ConfigGroups(
    modifier: Modifier = Modifier,
    search: String = "",
    onSearchChange: (String) -> Unit = {},
    groups: ImmutableList<ConfigGroupItem> = persistentListOf(),
    enabled: Boolean = true,
    onValueChange: (ConfigItem, ConfigValue) -> Unit = { _, _ -> }
) {
    val typography = LocalTypography.current

    Column(modifier = modifier.fillMaxWidth()) {
        Input(
            modifier = Modifier
                .testTag(tag = "config_search")
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp),
            value = search,
            onValueChange = onSearchChange,
            label = getTranslation(key = "config_search"),
            maxLines = 1,
            leadingIcon = { Icon(imageVector = Icons.Default.Search) },
            trailingIcon = if (search.isNotEmpty()) {
                {
                    Button(
                        modifier = Modifier.testTag(tag = "config_search_clear"),
                        style = ButtonStyle.TEXT,
                        content = { Icon(imageVector = Icons.Default.Close, contentDescription = getTranslation(key = "config_search_clear")) },
                        onClick = { onSearchChange("") }
                    )
                }
            } else null,
        )
        if (groups.isEmpty()) Text(
            modifier = Modifier
                .testTag(tag = "config_no_results")
                .padding(horizontal = 16.dp, vertical = 8.dp),
            text = getTranslation(key = "config_no_results"),
            style = typography.bodyMedium
        )
        groups.forEach { group ->
            Section(label = group.name) {
                ConfigList(items = group.items, enabled = enabled, onValueChange = onValueChange)
            }
        }
    }
}

@PreviewLightDark
@Composable
private fun ConfigGroupsPreview() = Preview {
    InjectTranslations(
        translations = mapOf(
            "config_search" to "Search",
            "config_group_network" to "Network & sync",
            "config_group_push" to "Push & broadcast",
        )
    )
    ConfigGroups(
        groups = persistentListOf(
            ConfigGroupItem(
                name = "config_group_network",
                items = persistentListOf(ConfigItem(name = "http", description = "Toggles outbound networking.", value = ConfigValue.Toggle(value = true)))
            ),
            ConfigGroupItem(
                name = "config_group_push",
                items = persistentListOf(ConfigItem(name = "pushSocket", description = "Toggles the push WebSocket.", value = ConfigValue.Toggle(value = false)))
            ),
        )
    )
}

@PreviewLightDark
@Composable
private fun ConfigGroupsNoResultsPreview() = Preview {
    InjectTranslations(translations = mapOf("config_search" to "Search", "config_no_results" to "No flag or config matches the search"))
    ConfigGroups(search = "nothing")
}
