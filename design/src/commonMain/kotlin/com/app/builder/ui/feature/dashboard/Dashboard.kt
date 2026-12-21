package com.app.builder.ui.feature.dashboard

import kotlin.time.Duration
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.tooling.preview.PreviewLightDark
import androidx.compose.ui.unit.dp
import com.app.builder.core.locale.DateTimeParts
import com.app.builder.core.security.uuid
import com.app.builder.domain.equipment.Equipment
import com.app.builder.domain.task.Task
import com.app.builder.ui.InjectTranslations
import com.app.builder.ui.LocalTypography
import com.app.builder.ui.Preview
import com.app.builder.ui.core.button.Button
import com.app.builder.ui.core.button.ButtonStyle
import com.app.builder.ui.core.card.Card
import com.app.builder.ui.core.divider.Divider
import com.app.builder.ui.core.list.LazyColumn
import com.app.builder.ui.core.list.ListItem
import com.app.builder.ui.core.text.Text
import com.app.builder.ui.feature.equipment.EquipmentItem
import com.app.builder.ui.feature.equipment.translationKey
import com.app.builder.ui.feature.task.TaskItem
import com.app.builder.ui.getDateTime
import com.app.builder.ui.getTranslation

/**
 * The time worked by the current user, as shown by the [Dashboard].
 *
 * @property clockedInSince When the shift in progress started, or `null` when the user is not clocked in.
 * @property day The time of the ended shifts inside the last 24 hours.
 * @property week The time of the ended shifts inside the last 7 days.
 */
@Immutable
data class DashboardTime(
    val clockedInSince: Instant? = null,
    val day: Duration = Duration.ZERO,
    val week: Duration = Duration.ZERO,
)

/**
 * The sync status of the current user's changes on this device, as shown by the [Dashboard].
 *
 * @property waiting The number of changes waiting or being sent.
 * @property failed The number of changes that failed.
 */
@Immutable
data class DashboardSync(
    val waiting: Int = 0,
    val failed: Int = 0,
)

/**
 * The dashboard of the current user: a section with the time worked, one with the tasks to do, one with the linked equipments and one with the sync status.
 * A section is left out when its value is `null`, and each section has a button opening its full screen.
 *
 * @param modifier The [Modifier] to be applied to the root layout.
 * @param time The time worked, or `null` to leave its section out.
 * @param tasks The tasks to do, or `null` to leave their section out.
 * @param equipments The linked equipments, or `null` to leave their section out.
 * @param sync The sync status, or `null` to leave its section out.
 * @param onTimeClick Called when the button of the time section is clicked.
 * @param onTasksClick Called when the button of the tasks section is clicked.
 * @param onEquipmentsClick Called when the button of the equipments section is clicked.
 * @param onSyncClick Called when the button of the sync section is clicked.
 */
@Composable
fun Dashboard(
    modifier: Modifier = Modifier,
    time: DashboardTime? = null,
    tasks: ImmutableList<TaskItem>? = null,
    equipments: ImmutableList<EquipmentItem>? = null,
    sync: DashboardSync? = null,
    onTimeClick: () -> Unit = {},
    onTasksClick: () -> Unit = {},
    onEquipmentsClick: () -> Unit = {},
    onSyncClick: () -> Unit = {},
) {
    LazyColumn(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(space = 24.dp),
    ) {
        if (time != null) item(key = "time") {
            DashboardSection(tag = "dashboard_time", onClick = onTimeClick) {
                ListItem(
                    modifier = Modifier.testTag(tag = "dashboard_clocked_in"),
                    headlineText = time.clockedInSince
                        ?.let { getTranslation(key = "dashboard_clocked_in", args = arrayOf(getDateTime(utc = it.toString(), parts = DateTimeParts(second = false)))) }
                        ?: getTranslation(key = "dashboard_clocked_out"),
                )
                Divider()
                DashboardValue(tag = "dashboard_day", value = time.day.toText())
                Divider()
                DashboardValue(tag = "dashboard_week", value = time.week.toText())
            }
        }
        if (tasks != null) item(key = "tasks") {
            DashboardSection(tag = "dashboard_tasks", onClick = onTasksClick) {
                if (tasks.isEmpty()) DashboardEmpty(tag = "dashboard_tasks_empty")
                tasks.forEachIndexed { index, item ->
                    if (index > 0) Divider()
                    ListItem(
                        modifier = Modifier.testTag(tag = item.task.uuid.toString()),
                        headlineText = item.task.title,
                        supportingText = item.task.description.takeIf { it.isNotBlank() },
                        supportingMaxLines = 2,
                    )
                }
            }
        }
        if (equipments != null) item(key = "equipments") {
            DashboardSection(tag = "dashboard_equipments", onClick = onEquipmentsClick) {
                if (equipments.isEmpty()) DashboardEmpty(tag = "dashboard_equipments_empty")
                equipments.forEachIndexed { index, item ->
                    if (index > 0) Divider()
                    ListItem(
                        modifier = Modifier.testTag(tag = item.equipment.uuid.toString()),
                        headlineText = item.equipment.name,
                        supportingText = getTranslation(key = item.equipment.status.translationKey),
                    )
                }
            }
        }
        if (sync != null) item(key = "sync") {
            DashboardSection(tag = "dashboard_sync", onClick = onSyncClick) {
                DashboardValue(tag = "dashboard_sync_waiting", value = sync.waiting.toString())
                Divider()
                DashboardValue(tag = "dashboard_sync_failed", value = sync.failed.toString())
            }
        }
    }
}

/**
 * A titled card of the [Dashboard], with a button opening the full screen of the section.
 *
 * @param tag The translation key of the section title, also the test tag of the section. With a `_open` suffix it is the test tag of the button.
 * @param onClick Called when the button is clicked.
 * @param content The rows of the card.
 */
@Composable
private fun DashboardSection(tag: String, onClick: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    val typography = LocalTypography.current

    Column(
        modifier = Modifier.testTag(tag = tag).fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(space = 8.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(text = getTranslation(key = tag), style = typography.titleMedium)
            Button(
                modifier = Modifier.testTag(tag = "${tag}_open"),
                style = ButtonStyle.TEXT,
                text = getTranslation(key = "dashboard_open"),
                onClick = { onClick() }
            )
        }
        Card(content = content)
    }
}

/**
 * A row of the [Dashboard] naming a value and showing it at its end.
 *
 * @param tag The translation key of the value's name, also the test tag of the row.
 * @param value The value as shown.
 */
@Composable
private fun DashboardValue(tag: String, value: String) {
    val typography = LocalTypography.current

    ListItem(
        modifier = Modifier.testTag(tag = tag),
        headlineText = getTranslation(key = tag),
        trailingContent = { Text(text = value, style = typography.bodyLarge) },
    )
}

/**
 * The row of a [Dashboard] section that has nothing to show.
 *
 * @param tag The translation key of the text, also the test tag of the row.
 */
@Composable
private fun DashboardEmpty(tag: String) {
    val typography = LocalTypography.current

    Text(
        modifier = Modifier
            .testTag(tag = tag)
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 16.dp),
        text = getTranslation(key = tag),
        style = typography.bodyMedium
    )
}

/**
 * Returns this duration as whole hours and minutes, such as `7h 30m`.
 *
 * @return The duration as text.
 */
private fun Duration.toText(): String = "${inWholeHours}h ${inWholeMinutes % 60}m"

@PreviewLightDark
@Composable
private fun DashboardPreview() = Preview {
    InjectTranslations(
        translations = mapOf(
            "dashboard_time" to "My time",
            "dashboard_clocked_in" to "Clocked in since %1\$s",
            "dashboard_day" to "Last 24 hours",
            "dashboard_week" to "Last 7 days",
            "dashboard_tasks" to "My tasks",
            "dashboard_equipments" to "My equipments",
            "dashboard_sync" to "Sync",
            "dashboard_sync_waiting" to "Waiting to sync",
            "dashboard_sync_failed" to "Failed",
            "dashboard_open" to "See all",
            "equipment_status_working" to "Working",
            "equipment_status_malfunctioning" to "Malfunctioning",
        )
    )
    Dashboard(
        time = DashboardTime(clockedInSince = Instant.parse(input = "2026-12-21T08:30:00Z"), day = 3.hours + 15.minutes, week = 24.hours + 40.minutes),
        tasks = persistentListOf(TaskItem(task = Task(title = "Replace the lobby lights", description = "Second floor", state = Task.State.TODO, userUuid = uuid()))),
        equipments = persistentListOf(EquipmentItem(equipment = Equipment(name = "Boiler", status = Equipment.Status.MALFUNCTIONING))),
        sync = DashboardSync(waiting = 2, failed = 1),
    )
}
