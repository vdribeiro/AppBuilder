package com.app.builder.ui.feature.timepunch

import androidx.compose.runtime.Immutable
import com.app.builder.domain.timepunch.TimePunch

/**
 * A time punch as shown by [TimePunchList] and [TimePunchCard].
 *
 * @property timePunch The time punch.
 * @property userName The name of the user that punched the clock, or `null` when it is unknown.
 * @property location The location recorded with the time punch as shown by [TimePunchCard], or `null` when it has none.
 */
@Immutable
data class TimePunchItem(
    val timePunch: TimePunch,
    val userName: String? = null,
    val location: String? = null,
)
