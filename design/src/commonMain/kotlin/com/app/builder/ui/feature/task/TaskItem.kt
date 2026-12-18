package com.app.builder.ui.feature.task

import androidx.compose.runtime.Immutable
import com.app.builder.domain.task.Task

/**
 * A task as shown by [TaskList] and [TaskCard].
 *
 * @property task The task.
 * @property userName The name of the user the task is assigned to, or `null` when the user is unknown.
 */
@Immutable
data class TaskItem(
    val task: Task,
    val userName: String? = null,
)
