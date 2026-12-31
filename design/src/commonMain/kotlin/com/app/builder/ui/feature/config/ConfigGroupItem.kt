package com.app.builder.ui.feature.config

import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import androidx.compose.runtime.Stable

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
