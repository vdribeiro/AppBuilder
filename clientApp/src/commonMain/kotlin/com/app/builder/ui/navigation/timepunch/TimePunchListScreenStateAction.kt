package com.app.builder.ui.navigation.timepunch

import kotlin.uuid.Uuid
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.ImmutableSet
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.persistentSetOf
import com.app.builder.domain.timepunch.TimePunch
import com.app.builder.ui.feature.timepunch.TimePunchItem

/** Actions that can be dispatched to a time punch list store. */
sealed interface TimePunchListScreenAction {
    /**
     * Selects a time punch, navigating to its detail screen.
     *
     * @param timePunchUuid UUID of the time punch that was selected.
     */
    data class SelectTimePunch(val timePunchUuid: String): TimePunchListScreenAction
    /** Punches the clock for the current user, recording the last known location of this device with the punch. */
    data object Punch: TimePunchListScreenAction

    /** Requests a time punches sync. */
    data object SyncTimePunches: TimePunchListScreenAction
}

/**
 * State of the time punch list.
 *
 * @property timePunches Time punches currently displayed.
 * @property visibleProperties Time punch properties shown on each row.
 * @property openTimePunchUuid UUID of the time punch whose detail screen is open, or `null` when none is.
 * @property userUuid UUID of the current user, or `null` when no user is signed in.
 * @property punchable Whether the current user can create a time punch for itself.
 * @property locationRecordable Whether the current user can create a device location for itself. A punch stores its location only when this is `true`.
 * @property selectedTimePunchUuid UUID of the time punch selected or punched last, kept after its detail screen closes, or `null` when there is none.
 */
data class TimePunchListScreenState(
    val timePunches: ImmutableList<TimePunchItem> = persistentListOf(),
    val visibleProperties: ImmutableSet<TimePunch.Property> = persistentSetOf(),
    val openTimePunchUuid: String? = null,
    val userUuid: Uuid? = null,
    val punchable: Boolean = false,
    val locationRecordable: Boolean = false,
    val selectedTimePunchUuid: String? = null,
)
