package com.app.builder.ui.feature.task

import androidx.compose.runtime.Immutable
import com.app.builder.domain.task.Task

/**
 * A task as shown by [TaskList] and [TaskCard].
 *
 * @property task The task.
 */
@Immutable
data class TaskItem(
    val task: Task,
)
