package com.app.builder.ui.component.list

import androidx.compose.runtime.Stable

/**
 * File item.
 *
 * @property path The absolute path of the file, used as the item's identity.
 * @property name The file name shown as the headline.
 * @property size The already formatted size of the file. Defaults to `null`.
 * @property modifiedAt When the file was last modified, as a UTC ISO-8601 string shown as a localized date-time. Defaults to `null`.
 */
@Stable
data class DeviceFileItem(
    val path: String,
    val name: String,
    val size: String? = null,
    val modifiedAt: String? = null
)
