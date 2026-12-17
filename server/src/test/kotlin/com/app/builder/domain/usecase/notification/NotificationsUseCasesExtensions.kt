package com.app.builder.domain.usecase.notification

import kotlin.uuid.Uuid
import kotlinx.coroutines.flow.first
import com.app.builder.domain.EntityType
import com.app.builder.domain.notification.NotificationPreference
import com.app.builder.domain.push.PushPayload
import com.app.builder.test.FakeData

/**
 * Saves [FakeData.adminEntityNotification] with the admin as its owner, shown by the admin's preference, which, of the seeded accounts, only the admin can read.
 *
 * @receiver The notifications use cases that save it.
 * @return The result of [NotificationsUseCases.saveNotification].
 */
internal suspend fun NotificationsUseCases.saveAdminEntityNotification(): Boolean = with(receiver = FakeData.adminEntityNotification) {
    setPreference(userUuid = userUuid, preference = NotificationPreference(entityType = entityType, shown = true))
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

/**
 * Gets the pending entity notifications of a user about an entity type.
 *
 * @receiver The notifications use cases to read them from.
 * @param userUuid The UUID of the user.
 * @param entityType The type of the entities.
 * @return The pending entity notifications of the user about [entityType].
 */
internal suspend fun NotificationsUseCases.getEntityNotifications(userUuid: Uuid, entityType: EntityType): List<PushPayload.EntityNotification> =
    observeNotifications(userUuid = userUuid).first()
        .filterIsInstance<PushPayload.EntityNotification>()
        .filter { it.entityType == entityType }
