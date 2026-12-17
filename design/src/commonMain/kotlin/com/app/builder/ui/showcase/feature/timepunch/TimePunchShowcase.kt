package com.app.builder.ui.showcase.feature.timepunch

import kotlin.time.Instant
import kotlin.uuid.Uuid
import kotlinx.collections.immutable.PersistentSet
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.persistentSetOf
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.PreviewLightDark
import androidx.compose.ui.unit.dp
import com.app.builder.core.security.uuid
import com.app.builder.domain.timepunch.TimePunch
import com.app.builder.ui.Preview
import com.app.builder.ui.feature.timepunch.ShiftItem
import com.app.builder.ui.feature.timepunch.TimePunchCard
import com.app.builder.ui.feature.timepunch.TimePunchItem
import com.app.builder.ui.feature.timepunch.TimePunchList
import com.app.builder.ui.feature.timepunch.WorkingHoursReport
import com.app.builder.ui.showcase.ShowcaseSection

/** Displays the time punch list, the list as a picker, the time punch card read-only and editable, and the working hours report. */
@Composable
fun TimePunchShowcase() {
    Column(
        modifier = Modifier.padding(all = 16.dp),
        verticalArrangement = Arrangement.spacedBy(space = 32.dp),
    ) {
        ShowcaseSection(title = "Time punch list") { TimePunchListPreview() }
        ShowcaseSection(title = "Time punch picker") { TimePunchPickerPreview() }
        ShowcaseSection(title = "Time punch card") { TimePunchCardPreview() }
        ShowcaseSection(title = "Editable time punch card") { TimePunchCardEditablePreview() }
        ShowcaseSection(title = "Working hours report") { WorkingHoursReportPreview() }
    }
}

/** Displays a time punch list with every property visible, where tapping a row selects it. */
@Composable
private fun TimePunchListPreview() {
    val items = rememberTimePunchItems()
    var selectedUuid by remember { mutableStateOf<String?>(value = null) }
    TimePunchList(
        modifier = Modifier.height(height = 240.dp),
        items = items,
        selectedUuid = selectedUuid,
        onClick = { selectedUuid = it.timePunch.uuid.toString() }
    )
}

/** Displays a time punch list as a picker, where tapping a row ticks or unticks it. */
@Composable
private fun TimePunchPickerPreview() {
    val items = rememberTimePunchItems()
    var checkedUuids by remember { mutableStateOf<PersistentSet<Uuid>>(value = persistentSetOf()) }
    TimePunchList(
        modifier = Modifier.height(height = 240.dp),
        items = items,
        checkedUuids = checkedUuids,
        onClick = {
            val uuid = it.timePunch.uuid
            checkedUuids = if (uuid in checkedUuids) checkedUuids.removing(element = uuid) else checkedUuids.adding(element = uuid)
        }
    )
}

/** Displays a read-only time punch card with a user name and a location that can be clicked. */
@Composable
private fun TimePunchCardPreview() {
    val item = remember {
        TimePunchItem(
            timePunch = TimePunch(
                modifiedAt = Instant.parse(input = "2026-11-09T10:00:00Z"),
                userUuid = uuid(),
                time = Instant.parse(input = "2026-11-09T09:00:00Z"),
                deviceLocationUuid = uuid()
            ),
            userName = "Vitor Ribeiro",
            location = "38.7223, -9.1393"
        )
    }
    TimePunchCard(
        item = item,
        onLocationClick = {}
    )
}

/** Displays an editable time punch card, where clicking the user switches between two users and picking a time changes the time punch's time. */
@Composable
private fun TimePunchCardEditablePreview() {
    var item by remember {
        mutableStateOf(
            value = TimePunchItem(
                timePunch = TimePunch(
                    modifiedAt = Instant.parse(input = "2026-11-09T10:00:00Z"),
                    userUuid = uuid(),
                    time = Instant.parse(input = "2026-11-09T09:00:00Z"),
                    source = TimePunch.Source.NFC
                ),
                userName = "Vitor Ribeiro",
                location = "38.7223, -9.1393"
            )
        )
    }
    TimePunchCard(
        item = item,
        enabled = true,
        onUserClick = { item = item.copy(userName = if (item.userName == "Vitor Ribeiro") "Jane Doe" else "Vitor Ribeiro") },
        onTimeChange = { item = item.copy(timePunch = item.timePunch.copy(time = Instant.parse(input = it))) },
        onLocationClick = {}
    )
}

/** Displays a working hours report with three shifts, one too long and one in progress, where the user, range and longest shift can be changed. */
@Composable
private fun WorkingHoursReportPreview() {
    var userName by remember { mutableStateOf(value = "Vitor Ribeiro") }
    var from by remember { mutableStateOf(value = "2026-11-09T00:00:00Z") }
    var to by remember { mutableStateOf(value = "2026-11-16T00:00:00Z") }
    var maxShiftHours by remember { mutableStateOf(value = "8") }
    val shifts = remember {
        persistentListOf(
            ShiftItem(
                uuid = "1",
                start = "2026-11-09T22:00:00Z",
                end = "2026-11-10T06:00:00Z",
                duration = "8h 0m",
                startLocation = "38.7223, -9.1393",
                endLocation = "38.7223, -9.1393"
            ),
            ShiftItem(
                uuid = "2",
                start = "2026-11-10T22:00:00Z",
                end = "2026-11-11T14:30:00Z",
                duration = "16h 30m",
                warning = true
            ),
            ShiftItem(
                uuid = "3",
                start = "2026-11-15T22:00:00Z",
                duration = "2h 0m"
            ),
        )
    }
    WorkingHoursReport(
        modifier = Modifier.height(height = 480.dp),
        userName = userName,
        onUserClick = { userName = if (userName == "Vitor Ribeiro") "Jane Doe" else "Vitor Ribeiro" },
        from = from,
        onFromChange = { from = it },
        to = to,
        onToChange = { to = it },
        maxShiftHours = maxShiftHours,
        onMaxShiftHoursChange = { maxShiftHours = it },
        total = "26h 30m",
        shifts = shifts
    )
}

/**
 * Remembers sample time punches: a manual punch, an NFC punch with a device location, and a deleted punch of another user.
 *
 * @return The sample time punch items.
 */
@Composable
private fun rememberTimePunchItems() = remember {
    val userUuid = uuid()
    persistentListOf(
        TimePunchItem(
            timePunch = TimePunch(
                modifiedAt = Instant.parse(input = "2026-11-09T09:00:00Z"),
                userUuid = userUuid,
                time = Instant.parse(input = "2026-11-09T09:00:00Z")
            ),
            userName = "Vitor Ribeiro"
        ),
        TimePunchItem(
            timePunch = TimePunch(
                modifiedAt = Instant.parse(input = "2026-11-09T18:00:00Z"),
                userUuid = userUuid,
                time = Instant.parse(input = "2026-11-09T18:00:00Z"),
                source = TimePunch.Source.NFC,
                deviceLocationUuid = uuid()
            ),
            userName = "Vitor Ribeiro"
        ),
        TimePunchItem(
            timePunch = TimePunch(
                modifiedAt = Instant.parse(input = "2026-11-10T10:00:00Z"),
                deletedAt = Instant.parse(input = "2026-11-10T10:00:00Z"),
                userUuid = uuid(),
                time = Instant.parse(input = "2026-11-10T09:00:00Z")
            ),
            userName = "Jane Doe"
        ),
    )
}

/** Previews the time punch showcase in light and dark themes. */
@PreviewLightDark
@Composable
private fun TimePunchShowcasePreview() = Preview {
    TimePunchShowcase()
}
