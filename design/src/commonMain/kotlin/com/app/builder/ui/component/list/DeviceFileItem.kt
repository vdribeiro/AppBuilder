package com.app.builder.ui.component.list

import androidx.compose.runtime.Stable

/** The kinds of file the application holds on the device. */
enum class DeviceFileKind {
    /** A file the application saved for the user in the data directory. */
    FILE,
    /** A file the application saved for the user in the cache directory. */
    CACHE,
    /** A file the application needs to work, which cannot be opened or deleted. */
    SYSTEM
}

/**
 * File item.
 *
 * @property path The absolute path of the file, used as the item's identity.
 * @property name The file name shown as the headline.
 * @property kind The kind of file, shown as the item's icon. Defaults to [DeviceFileKind.FILE].
 * @property size The already formatted size of the file. Defaults to `null`.
 * @property modifiedAt When the file was last modified, as a UTC ISO-8601 string shown as a localized date-time. Defaults to `null`.
 */
@Stable
data class DeviceFileItem(
    val path: String,
    val name: String,
    val kind: DeviceFileKind = DeviceFileKind.FILE,
    val size: String? = null,
    val modifiedAt: String? = null
)
