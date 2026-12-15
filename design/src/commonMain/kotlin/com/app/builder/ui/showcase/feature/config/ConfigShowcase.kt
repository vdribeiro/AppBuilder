package com.app.builder.ui.showcase.feature.config

import kotlinx.collections.immutable.PersistentList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toPersistentList
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.PreviewLightDark
import androidx.compose.ui.unit.dp
import com.app.builder.ui.Preview
import com.app.builder.ui.feature.config.ConfigGroupItem
import com.app.builder.ui.feature.config.ConfigGroups
import com.app.builder.ui.feature.config.ConfigItem
import com.app.builder.ui.feature.config.ConfigList
import com.app.builder.ui.feature.config.ConfigValue
import com.app.builder.ui.showcase.ShowcaseSection

/** Displays the config list editable and disabled, and the config groups with their search. */
@Composable
fun ConfigShowcase() {
    Column(
        modifier = Modifier.padding(all = 16.dp),
        verticalArrangement = Arrangement.spacedBy(space = 32.dp),
    ) {
        ShowcaseSection(title = "Config list") { ConfigListPreview() }
        ShowcaseSection(title = "Disabled config list") { ConfigListDisabledPreview() }
        ShowcaseSection(title = "Config groups") { ConfigGroupsPreview() }
    }
}

/** Displays an editable config list of toggle and form values, where toggling or typing changes the entry's value. */
@Composable
private fun ConfigListPreview() {
    var items by remember { mutableStateOf<PersistentList<ConfigItem>>(value = sampleConfigItems()) }
    ConfigList(
        items = items,
        onValueChange = { item, value ->
            items = items.map { if (it.uuid == item.uuid) it.copy(value = value) else it }.toPersistentList()
        }
    )
}

/** Displays the sample entries in two groups below a search field, where typing filters the entries by name and toggling or typing changes an entry's value. */
@Composable
private fun ConfigGroupsPreview() {
    var items by remember { mutableStateOf<PersistentList<ConfigItem>>(value = sampleConfigItems()) }
    var search by remember { mutableStateOf(value = "") }
    val shown = items.filter { it.name.contains(other = search.replace(oldValue = " ", newValue = ""), ignoreCase = true) }
    ConfigGroups(
        search = search,
        onSearchChange = { search = it },
        groups = listOf("Network" to shown.filter { it.name.startsWith(prefix = "http") }, "Other" to shown.filterNot { it.name.startsWith(prefix = "http") })
            .filter { it.second.isNotEmpty() }
            .map { [name, groupItems] -> ConfigGroupItem(name = name, items = groupItems.toPersistentList()) }
            .toPersistentList(),
        onValueChange = { item, value ->
            items = items.map { if (it.uuid == item.uuid) it.copy(value = value) else it }.toPersistentList()
        }
    )
}

/** Displays a disabled config list of toggle and form values. */
@Composable
private fun ConfigListDisabledPreview() {
    val items = remember { sampleConfigItems() }
    ConfigList(
        items = items,
        enabled = false
    )
}

/**
 * Builds sample config entries: a toggle, a form value, and a pending toggle.
 *
 * @return The sample config items.
 */
private fun sampleConfigItems(): PersistentList<ConfigItem> = persistentListOf(
    ConfigItem(
        name = "http",
        description = "Toggles outbound networking.",
        value = ConfigValue.Toggle(value = true)
    ),
    ConfigItem(
        name = "httpConnectTimeoutMillis",
        description = "Maximum time in milliseconds allowed to establish a connection with the server.",
        value = ConfigValue.Form(value = "20000")
    ),
    ConfigItem(
        name = "deviceLocation",
        description = "Toggles recording the device location with each time punch.",
        pending = true,
        value = ConfigValue.Toggle(value = false)
    ),
)

/** Previews the config showcase in light and dark themes. */
@PreviewLightDark
@Composable
private fun ConfigShowcasePreview() = Preview {
    ConfigShowcase()
}
