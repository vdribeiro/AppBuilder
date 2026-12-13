package com.app.builder.domain.usecase.notification

import kotlinx.coroutines.flow.first
import com.app.builder.domain.PushPayload
import com.app.builder.test.FakeData

/**
 * Saves [FakeData.adminEntityNotification] with the admin as its owner, which, of the seeded accounts, only the admin can read.
 *
 * @receiver The notifications use cases that save it.
 * @return The result of [NotificationsUseCases.saveNotification].
 */
internal suspend fun NotificationsUseCases.saveAdminEntityNotification(): Boolean = with(receiver = FakeData.adminEntityNotification) {
    saveNotification(
        title = title,
        description = description,
        entityType = entityType,
        entityUuid = requireNotNull(value = entityUuid),
        ownerUuid = userUuid
    )
}

/**
 * Gets the pending entity notifications of the admin, each with the UUID of [FakeData.adminEntityNotification].
 *
 * @receiver The notifications use cases to read them from.
 * @return The pending entity notifications of the admin.
 */
internal suspend fun NotificationsUseCases.getAdminEntityNotifications(): List<PushPayload.EntityNotification> =
    observeNotifications(userUuid = FakeData.adminUser.uuid).first()
        .filterIsInstance<PushPayload.EntityNotification>()
        .map { it.copy(uuid = FakeData.adminEntityNotification.uuid) }
