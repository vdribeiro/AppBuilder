package com.app.builder.ui.navigation.report

import kotlinx.serialization.Serializable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.ui.graphics.vector.ImageVector
import com.app.builder.core.config.ClientFlags

/**
 * The kinds of report, in display order.
 *
 * @property translationKey The translation key of the report's name.
 * @property descriptionKey The translation key of the report's description.
 * @property icon The report's icon.
 * @property enabled Whether the client feature flags enable the report.
 */
@Serializable
enum class ReportType(
    val translationKey: String,
    val descriptionKey: String,
    val icon: ImageVector,
    val enabled: (ClientFlags) -> Boolean,
) {
    /** The hours worked by a user over a range, computed from their time punches. */
    WORKING_HOURS(translationKey = "report_working_hours", descriptionKey = "report_working_hours_description", icon = Icons.Default.Schedule, enabled = { it.timePunches })
}
