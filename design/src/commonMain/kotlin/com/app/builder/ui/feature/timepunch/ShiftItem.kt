package com.app.builder.ui.feature.timepunch

import androidx.compose.runtime.Stable

/**
 * Shift item.
 *
 * @property uuid A unique identifier of the shift.
 * @property start The start of the shift, as a UTC ISO-8601 string shown as a localized date-time.
 * @property end The end of the shift, as a UTC ISO-8601 string shown as a localized date-time, or `null` while the shift is in progress.
 * @property duration The duration of the shift, shown as given.
 * @property startLocation The location recorded at the start of the shift, shown as given. Defaults to `null`.
 * @property endLocation The location recorded at the end of the shift, shown as given. Defaults to `null`.
 * @property warning Whether the shift is longer than the longest shift allowed.
 * @property startWarning The translation key of the warning of the time punch that starts the shift, or `null` when it has none.
 * @property endWarning The translation key of the warning of the time punch that ends the shift, or `null` when it has none.
 */
@Stable
data class ShiftItem(
    val uuid: String,
    val start: String,
    val end: String? = null,
    val duration: String = "",
    val startLocation: String? = null,
    val endLocation: String? = null,
    val warning: Boolean = false,
    val startWarning: String? = null,
    val endWarning: String? = null,
) {
    /** Whether the shift has a warning: it is longer than the longest shift allowed, or one of its time punches has a warning. */
    val warned: Boolean
        get() = warning || startWarning != null || endWarning != null
}
