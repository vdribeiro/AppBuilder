package com.app.builder.ui.navigation.configs

import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import androidx.compose.runtime.Stable
import com.app.builder.domain.EntityType
import com.app.builder.ui.component.list.ConfigItem
import com.app.builder.ui.component.list.ConfigValue

/** Actions dispatched by the config UI. */
sealed interface ConfigScreenAction {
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
    ): ConfigScreenAction

    /**
     * Shows the client or the server section of the selected kind, or of the other kind when the current user may not read that one.
     *
     * @param kind true for the server sections, false for the client ones.
     */
    data class SelectKind(val kind: Boolean): ConfigScreenAction

    /**
     * Shows the flags or the configs section of the selected side, when the current user may read it.
     *
     * @param flag Whether the flags section is shown instead of the configs one.
     */
    data class SelectFlag(val flag: Boolean): ConfigScreenAction
}

/**
 * State for the config screen, holding every section the current user may read and the one shown.
 *
 * @property sections Config sections the current user may read, in [ConfigType] order.
 * @property selected The config type whose section is shown.
 */
data class ConfigScreenState(
    val sections: ImmutableList<ConfigSection> = persistentListOf(),
    val selected: ConfigType = ConfigType.CLIENT_FLAG,
) {
    /** The section of [selected], or `null` when the current user may not read it. */
    val section: ConfigSection? get() = sections.firstOrNull { it.configType == selected }

    /**
     * Whether the current user may read the section of the given side and kind.
     *
     * @param server Whether the section holds server entries.
     * @param flag Whether the section holds flags.
     * @return `true` if such a section is listed.
     */
    fun has(server: Boolean, flag: Boolean): Boolean = sections.any { it.configType.server == server && it.configType.flag == flag }
}

/**
 * One section of the config screen, holding the entries of a single [ConfigType].
 *
 * @property configType Which set of client or server flags/configs this section holds.
 * @property items Config entries of that type.
 * @property editable Whether the current user has write permission on this config type.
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
 * @property entityType The [EntityType] whose permission grants access to this config type.
 */
enum class ConfigType(
    val server: Boolean,
    val flag: Boolean,
    val entityType: EntityType
) {
    /** Client feature flags. */
    CLIENT_FLAG(server = false, flag = true, entityType = EntityType.CLIENT_FLAG),
    /** Client configs. */
    CLIENT_CONFIG(server = false, flag = false, entityType = EntityType.CLIENT_CONFIG),
    /** Server feature flags. */
    SERVER_FLAG(server = true, flag = true, entityType = EntityType.SERVER_FLAG),
    /** Server configs. */
    SERVER_CONFIG(server = true, flag = false, entityType = EntityType.SERVER_CONFIG);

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
