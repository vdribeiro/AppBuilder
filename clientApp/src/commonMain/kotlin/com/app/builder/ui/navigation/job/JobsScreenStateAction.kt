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

    /**
     * Opens the dialog asking to confirm that a failed job is discarded.
     *
     * @param uuid UUID of the job.
     */
    data class OpenDiscardDialog(val uuid: Uuid): JobsScreenAction

    /** Closes the discard dialog without discarding the job. */
    data object DismissDiscardDialog: JobsScreenAction

    /** Cancels the failed job of the discard dialog and closes the dialog. */
    data object Discard: JobsScreenAction
}

/**
 * State of the Jobs Screen.
 *
 * @property waiting The current user's jobs waiting or being sent, oldest first.
 * @property failed The current user's jobs that failed, oldest first.
 * @property discardDialogJob The UUID of the failed job the discard dialog asks about, or `null` when the dialog is closed.
 */
data class JobsScreenState(
    val waiting: ImmutableList<JobItem> = persistentListOf(),
    val failed: ImmutableList<JobItem> = persistentListOf(),
    val discardDialogJob: Uuid? = null,
)
