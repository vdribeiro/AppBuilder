package com.app.builder.ui.feature.config

import androidx.compose.runtime.Stable
import com.app.builder.core.security.uuid

/**
 * A config entry.
 *
 * @property uuid A unique identifier of the config. Defaults to a random UUID.
 * @property name The name of the config entry.
 * @property description A human-readable explanation of what the entry controls.
 * @property translationKey The translation key of the entry's displayed name, and with a `_description` suffix of its displayed description, or an empty key to show [name] as a label and [description] as given.
 * @property pending Whether an edit to this entry is currently being persisted.
 * @property value The current [ConfigValue].
 */
@Stable
data class ConfigItem(
    val uuid: String = uuid().toString(),
    val name: String = "",
    val description: String = "",
    val translationKey: String = "",
    val pending: Boolean = false,
    val value: ConfigValue = ConfigValue.Toggle(value = false),
)
