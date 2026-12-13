package com.app.builder.domain.usecase.notification

import kotlin.uuid.Uuid

/**
 * The user and device that made a change.
 *
 * @property userUuid The unique identifier of the user that made the change.
 * @property deviceUuid The unique identifier of the device the change was made on.
 */
data class Author(
    val userUuid: Uuid,
    val deviceUuid: Uuid,
)
