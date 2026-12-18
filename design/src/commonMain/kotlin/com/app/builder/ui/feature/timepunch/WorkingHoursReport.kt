package com.app.builder.ui.feature.timepunch

import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Warning
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.tooling.preview.PreviewLightDark
import androidx.compose.ui.unit.dp
import com.app.builder.ui.InjectTranslations
import com.app.builder.ui.LocalTypography
import com.app.builder.ui.Preview
import com.app.builder.ui.component.field.BooleanField
import com.app.builder.ui.component.field.DateTimeField
import com.app.builder.ui.component.field.FieldValue
import com.app.builder.ui.component.field.TextField
import com.app.builder.ui.component.list.EntityRow
import com.app.builder.ui.core.button.Chip
import com.app.builder.ui.core.card.Card
import com.app.builder.ui.core.image.Icon
import com.app.builder.ui.core.list.LazyColumn
import com.app.builder.ui.core.text.Text
import com.app.builder.ui.getDateTime
import com.app.builder.ui.getTranslation

/**
 * The working hours report of a user: a card with the user, the range, the longest shift allowed and whether only the shifts with warnings are shown, all of which can be changed, and the total time worked, followed by a row for each shift.
 * A shift row shows its start and end, its duration and the locations recorded at its start and end. A shift longer than the longest shift allowed, or with a time punch that has a warning, shows a warning telling why.
 *
 * @param modifier The [Modifier] to be applied to the root layout.
 * @param userName The name of the user the report is for.
 * @param onUserClick Callback for when the user is clicked.
 * @param from The start of the range, as a UTC ISO-8601 string shown as a localized date-time.
 * @param onFromChange Callback for when the start of the range changes, with the new time as a UTC ISO-8601 string.
 * @param to The end of the range, as a UTC ISO-8601 string shown as a localized date-time.
 * @param onToChange Callback for when the end of the range changes, with the new time as a UTC ISO-8601 string.
 * @param maxShiftHours The longest shift allowed, in hours, shown as given.
 * @param onMaxShiftHoursChange Callback for when the longest shift allowed changes.
 * @param onlyWarnings Whether only the shifts with warnings are shown.
 * @param onOnlyWarningsChange Callback for when showing only the shifts with warnings changes.
 * @param total The total time worked, shown as given.
 * @param shifts An [ImmutableList] of [ShiftItem]s.
 */
@Composable
fun WorkingHoursReport(
    modifier: Modifier = Modifier,
    userName: String? = null,
    onUserClick: () -> Unit = {},
    from: String? = null,
    onFromChange: (String) -> Unit = {},
    to: String? = null,
    onToChange: (String) -> Unit = {},
    maxShiftHours: String = "",
    onMaxShiftHoursChange: (String) -> Unit = {},
    onlyWarnings: Boolean = false,
    onOnlyWarningsChange: (Boolean) -> Unit = {},
    total: String? = null,
    shifts: ImmutableList<ShiftItem> = persistentListOf(),
) {
    val typography = LocalTypography.current
    val inProgress = getTranslation(key = "report_working_hours_in_progress")
    val tooLong = getTranslation(key = "report_working_hours_too_long")

    LazyColumn(
        modifier = modifier
            .testTag(tag = "working_hours_report")
            .fillMaxSize(),
        horizontalAlignment = Alignment.Start,
    ) {
        item(key = "configuration") {
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(all = 8.dp)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 8.dp),
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(space = 4.dp),
                    ) {
                        Text(
                            text = getTranslation(key = "report_working_hours_user"),
                            maxLines = 1,
                            marquee = true,
                            style = typography.labelMedium
                        )
                        Chip(
                            modifier = Modifier.testTag(tag = "working_hours_user_pick"),
                            text = userName,
                            onClick = onUserClick
                        )
                    }
                    DateTimeField(
                        modifier = Modifier.testTag(tag = "working_hours_from"),
                        label = "report_working_hours_from",
                        value = from,
                        editing = true,
                        confirmLabel = "report_working_hours_picker_apply",
                        dismissLabel = "report_working_hours_picker_cancel",
                        onValueChange = onFromChange
                    )
                    DateTimeField(
                        modifier = Modifier.testTag(tag = "working_hours_to"),
                        label = "report_working_hours_to",
                        value = to,
                        editing = true,
                        confirmLabel = "report_working_hours_picker_apply",
                        dismissLabel = "report_working_hours_picker_cancel",
                        onValueChange = onToChange
                    )
                    TextField(
                        modifier = Modifier.testTag(tag = "working_hours_max_shift"),
                        label = "report_working_hours_max_shift",
                        value = maxShiftHours,
                        editing = true,
                        onValueChange = onMaxShiftHoursChange,
                        keyboardType = KeyboardType.Number
                    )
                    BooleanField(
                        modifier = Modifier.testTag(tag = "working_hours_only_warnings"),
                        label = "report_working_hours_only_warnings",
                        checked = onlyWarnings,
                        editing = true,
                        onCheckedChange = onOnlyWarningsChange
                    )
                    FieldValue(
                        modifier = Modifier.testTag(tag = "working_hours_total"),
                        label = "report_working_hours_total",
                        value = total
                    )
                }
            }
        }
        if (shifts.isEmpty()) item(key = "empty") {
            Text(
                modifier = Modifier
                    .testTag(tag = "working_hours_empty")
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp, vertical = 8.dp),
                text = getTranslation(key = "report_working_hours_empty"),
                style = typography.bodyMedium
            )
        }
        itemsIndexed(items = shifts, key = { _, item -> item.uuid }) { index, item ->
            val warnings = listOfNotNull(
                tooLong.takeIf { item.warning },
                item.startWarning?.let { getTranslation(key = "report_working_hours_start_warning", args = arrayOf(getTranslation(key = it))) },
                item.endWarning?.let { getTranslation(key = "report_working_hours_end_warning", args = arrayOf(getTranslation(key = it))) },
            )
            EntityRow(
                modifier = Modifier.testTag(tag = "working_hours_shift_$index"),
                headline = "${getDateTime(utc = item.start)} → ${item.end?.let { getDateTime(utc = it) } ?: inProgress}",
                supporting = listOfNotNull(item.duration, item.startLocation, item.endLocation).joinToString(separator = " · "),
                metadata = warnings,
                leadingContent = {
                    if (warnings.isNotEmpty()) Icon(
                        modifier = Modifier.testTag(tag = "working_hours_shift_warning_$index"),
                        imageVector = Icons.Default.Warning,
                        contentDescription = warnings.joinToString(separator = " · ")
                    )
                    else Icon(imageVector = Icons.Default.Schedule)
                }
            )
        }
    }
}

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

@PreviewLightDark
@Composable
private fun WorkingHoursReportPreview() = Preview {
    InjectTranslations(
        translations = mapOf(
            "report_working_hours_user" to "User",
            "report_working_hours_from" to "From",
            "report_working_hours_to" to "To",
            "report_working_hours_max_shift" to "Longest shift (hours)",
            "report_working_hours_only_warnings" to "Only shifts with warnings",
            "report_working_hours_total" to "Total",
            "report_working_hours_start_warning" to "Start: %1\$s",
            "report_working_hours_end_warning" to "End: %1\$s",
            "time_punch_warning_out_of_place" to "NFC Tag read away from its place",
            "report_working_hours_too_long" to "Longer than the longest shift, a punch may be missing",
            "report_working_hours_in_progress" to "In progress",
        )
    )
    WorkingHoursReport(
        userName = "Vitor Ribeiro",
        from = "2026-11-09T00:00:00Z",
        to = "2026-11-16T00:00:00Z",
        maxShiftHours = "8",
        total = "24h 30m",
        shifts = persistentListOf(
            ShiftItem(uuid = "1", start = "2026-11-09T22:00:00Z", end = "2026-11-10T06:00:00Z", duration = "8h 0m", startLocation = "38.7223, -9.1393", endLocation = "38.7223, -9.1393"),
            ShiftItem(uuid = "2", start = "2026-11-10T22:00:00Z", end = "2026-11-11T14:30:00Z", duration = "16h 30m", warning = true),
            ShiftItem(uuid = "3", start = "2026-11-15T22:00:00Z", duration = "2h 0m", startWarning = "time_punch_warning_out_of_place"),
        )
    )
}
