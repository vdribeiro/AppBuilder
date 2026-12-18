package com.app.builder.ui.navigation.timepunch

import kotlin.time.Duration.Companion.days
import kotlin.time.Instant
import kotlin.uuid.Uuid
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import com.app.builder.core.config.ClientConfigs
import com.app.builder.core.locale.now
import com.app.builder.ui.feature.timepunch.ShiftItem

/** Actions supported by the Working Hours Report Screen. */
sealed interface WorkingHoursReportScreenAction {
    /**
     * Changes the user the report is for.
     *
     * @param userUuid The unique identifier of the new user.
     */
    data class ChangeUser(val userUuid: Uuid): WorkingHoursReportScreenAction
    /**
     * Changes the start of the range.
     *
     * @param from The new start of the range.
     */
    data class ChangeFrom(val from: Instant): WorkingHoursReportScreenAction
    /**
     * Changes the end of the range.
     *
     * @param to The new end of the range.
     */
    data class ChangeTo(val to: Instant): WorkingHoursReportScreenAction
    /**
     * Changes the longest shift allowed.
     *
     * @param hours The new longest shift allowed, in hours, or `null` for no limit.
     */
    data class ChangeMaxShiftHours(val hours: Int?): WorkingHoursReportScreenAction
    /**
     * Changes whether only the shifts with warnings are shown.
     *
     * @param onlyWarnings Whether only the shifts with warnings are shown.
     */
    data class ChangeOnlyWarnings(val onlyWarnings: Boolean): WorkingHoursReportScreenAction
}

/**
 * State of the Working Hours Report Screen.
 *
 * @property userUuid UUID of the user the report is for, or `null` until the current user is known.
 * @property userName Name of the user the report is for, or `null` when it is not known.
 * @property from Start of the range.
 * @property to End of the range.
 * @property maxShiftHours Longest shift allowed, in hours, or `null` for no limit. Defaults to [ClientConfigs.workingHoursMaxShiftHours].
 * @property onlyWarnings Whether only the shifts with warnings are shown.
 * @property total Total time worked in the range, as shown.
 * @property shifts Shifts with time inside the range, or only the ones with a warning while [onlyWarnings].
 */
data class WorkingHoursReportScreenState(
    val userUuid: Uuid? = null,
    val userName: String? = null,
    val from: Instant = now() - 7.days,
    val to: Instant = now(),
    val maxShiftHours: Int? = ClientConfigs.value.workingHoursMaxShiftHours,
    val onlyWarnings: Boolean = false,
    val total: String = "",
    val shifts: ImmutableList<ShiftItem> = persistentListOf(),
)
