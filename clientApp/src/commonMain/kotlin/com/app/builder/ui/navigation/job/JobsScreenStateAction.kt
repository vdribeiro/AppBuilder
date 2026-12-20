package com.app.builder.ui.navigation.job

import kotlin.uuid.Uuid
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import com.app.builder.ui.feature.job.JobItem

/** Actions that can be dispatched to a jobs store. */
sealed interface JobsScreenAction {
    /**
     * Runs a retriable failed job again.
     *
     * @param uuid UUID of the job.
     */
    data class Retry(val uuid: Uuid): JobsScreenAction
}

/**
 * State of the Jobs Screen.
 *
 * @property waiting The current user's jobs waiting or being sent, oldest first.
 * @property failed The current user's jobs that failed, oldest first.
 */
data class JobsScreenState(
    val waiting: ImmutableList<JobItem> = persistentListOf(),
    val failed: ImmutableList<JobItem> = persistentListOf(),
)
