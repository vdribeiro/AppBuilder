package com.app.builder.domain.usecase.notification

import kotlin.uuid.Uuid
import kotlinx.coroutines.flow.Flow
import com.app.builder.domain.EntityType
import com.app.builder.domain.Permission
import com.app.builder.domain.PushPayload

/** Defines the business workflows for managing notification. */
interface NotificationsUseCases {

    /**
     * Observes a continuous stream of notifications for a specific user from the database.
     *
     * @param userUuid The target user's UUID.
     * @return A Flow emitting lists of notifications.
     */
    fun observeNotifications(userUuid: Uuid): Flow<List<PushPayload>>

    /**
     * Observes the notifications saved through this instance.
     *
     * @return A Flow emitting every notification saved through this instance.
     */
    fun observeSavedNotifications(): Flow<PushPayload>

    /**
     * Persists a notification to the database about an entity for each user with an active account with at least permission [Permission.READ] on [entityType], or its [ownerUuid].
     * The notification is shown only to the [ownerUuid] when the [author] is another user or unknown, and is silent for every other user.
     * The notifications of the [author]'s user carry the [Author.deviceUuid].
     * This emits it on [observeSavedNotifications] and fires the notification observers on every server instance.
     *
     * @param title The translation key of the notification title.
     * @param description The translation key of the notification description.
     * @param entityType The type of the entity.
     * @param entityUuid The UUID of the entity.
     * @param ownerUuid The UUID of the user that owns the entity or `null` when the entity has no owner.
     * @param author The user and device that made the change, or `null` when the server made it.
     * @return `true` if every notification was saved, or there was no user to notify, otherise `false` if the push flags are off, the users could not be read, or any notification was not saved.
     */
    suspend fun saveNotification(title: String, description: String, entityType: EntityType, entityUuid: Uuid, ownerUuid: Uuid? = null, author: Author? = null): Boolean

    /**
     * Deletes a notification in the database.
     *
     * @param notificationUuid The target notification UUID.
     * @return `true` if the notification was deleted successfully, `false` otherwise or no rows were affected.
     */
    suspend fun deleteNotification(notificationUuid: Uuid): Boolean
}
