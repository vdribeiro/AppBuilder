package com.app.builder.ui.navigation.configs

import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toPersistentList
import androidx.compose.runtime.Stable
import com.app.builder.ui.feature.config.ConfigGroupItem
import com.app.builder.ui.feature.config.ConfigItem
import com.app.builder.ui.feature.config.ConfigValue

/** Actions dispatched by the config UI. */
sealed interface ConfigsScreenAction {
    /**
     * Updates a single [ConfigItem] to the given [value].
     *
     * @param configType Config type the item belongs to.
     * @param item Config item being updated.
     * @param value New value for the config item.
     */
    data class UpdateValue(
        val configType: ConfigType,
        val item: ConfigItem,
        val value: ConfigValue
    ): ConfigsScreenAction

    /**
     * Shows the client or the server section of the selected kind.
     *
     * @param kind true for the server sections, false for the client ones.
     */
    data class SelectKind(val kind: Boolean): ConfigsScreenAction

    /**
     * Shows the flags or the configs section of the selected side.
     *
     * @param flag Whether the flags section is shown instead of the configs one.
     */
    data class SelectFlag(val flag: Boolean): ConfigsScreenAction

    /**
     * Filters the entries of every section by name and description.
     *
     * @param search The text to look for, or an empty text to show every entry.
     */
    data class Search(val search: String): ConfigsScreenAction
}

/**
 * State for the config screen, holding every section and the one shown.
 *
 * @property sections Config sections, in [ConfigType] order, or none when the current user may not read them.
 * @property selected The config type whose section is shown.
 * @property search The text the entries are filtered by, matched against their names, with or without spaces, and their descriptions, ignoring case.
 */
data class ConfigsScreenState(
    val sections: ImmutableList<ConfigSection> = persistentListOf(),
    val selected: ConfigType = ConfigType.CLIENT_FLAG,
    val search: String = "",
) {
    /** The section of [selected], or `null` when the current user may not read it. */
    val section: ConfigSection? get() = sections.firstOrNull { it.configType == selected }

    /** The entries of [section] matching [search], grouped by [ConfigGroup] in its order, leaving out the groups without any. */
    val groups: ImmutableList<ConfigGroupItem>
        get() {
            val section = section ?: return persistentListOf()
            val query = search.trim().lowercase()
            val compactQuery = query.replace(oldValue = " ", newValue = "")
            val byGroup = section.items
                .filter { query.isEmpty() || it.name.lowercase().contains(other = compactQuery) || it.description.lowercase().contains(other = query) }
                .groupBy { ConfigGroup.of(configType = section.configType, name = it.name) }
            return ConfigGroup.entries
                .mapNotNull { group -> byGroup[group]?.let { ConfigGroupItem(name = group.translationKey, items = it.toPersistentList()) } }
                .toPersistentList()
        }
}

/**
 * One section of the config screen, holding the entries of a single [ConfigType].
 *
 * @property configType Which set of client or server flags/configs this section holds.
 * @property items Config entries of that type.
 * @property editable Whether the current user may change the entries.
 */
@Stable
data class ConfigSection(
    val configType: ConfigType,
    val items: ImmutableList<ConfigItem> = persistentListOf(),
    val editable: Boolean = false
)

/**
 * Identifies one set of client or server flags/configs, rendered as its own section of the config screen.
 *
 * @property server Whether the entries belong to the server instead of the client.
 * @property flag Whether the entries are feature flags instead of configs.
 */
enum class ConfigType(
    val server: Boolean,
    val flag: Boolean,
) {
    /** Client feature flags. */
    CLIENT_FLAG(server = false, flag = true),
    /** Client configs. */
    CLIENT_CONFIG(server = false, flag = false),
    /** Server feature flags. */
    SERVER_FLAG(server = true, flag = true),
    /** Server configs. */
    SERVER_CONFIG(server = true, flag = false);

    companion object {
        /**
         * Gets the config type of the given side and kind.
         *
         * @param server Whether the entries belong to the server.
         * @param flag Whether the entries are feature flags.
         * @return The matching [ConfigType].
         */
        fun of(server: Boolean, flag: Boolean): ConfigType = entries.first { it.server == server && it.flag == flag }
    }
}
