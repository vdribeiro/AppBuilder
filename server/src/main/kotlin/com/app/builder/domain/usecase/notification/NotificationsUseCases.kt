package com.app.builder.domain.usecase.notification

import kotlin.uuid.Uuid
import kotlinx.coroutines.flow.Flow
import com.app.builder.domain.EntityType
import com.app.builder.domain.notification.NotificationPreference
import com.app.builder.domain.permission.PermissionAction
import com.app.builder.domain.permission.PermissionScope
import com.app.builder.domain.push.PushPayload
import com.app.builder.domain.usecase.Outcome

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
     * Persists a notification to the database about an entity, one for each user with an active account that can read the [entityType].
     * These are the [ownerUuid] of the entity and the accounts granted [PermissionAction.READ] on the type in [PermissionScope.ALL]. When the entity has no [ownerUuid], the accounts granted it in [PermissionScope.MINE] are included too.
     * For an entity type that has no read action, [PermissionAction.USE] is checked in its place. A notification about an [EntityType.ROLE] goes to every account, and one about an [EntityType.NOTIFICATION] only to the [ownerUuid].
     * The notification is never shown to the [author]. Otherwise, for an entity with an owner it is shown only to the [ownerUuid], and for an entity without one to every user,
     * as long as the user's [NotificationPreference] of [entityType] shows it. It is silent for every other user.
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
     * Gets the notification preferences of a user.
     *
     * @param userUuid The UUID of the user.
     * @return [Outcome.Success] with the preferences the user saved, or [Outcome.Error] when the operation failed.
     */
    suspend fun getPreferences(userUuid: Uuid): Outcome<List<NotificationPreference>>

    /**
     * Saves a notification preference of a user, unless the stored one of its entity type was made later.
     *
     * @param userUuid The UUID of the user.
     * @param preference The preference to save.
     * @return [Outcome.Success] with the stored preference of the entity type, or [Outcome.Error] when the operation failed.
     */
    suspend fun setPreference(userUuid: Uuid, preference: NotificationPreference): Outcome<NotificationPreference>

    /**
     * Deletes a notification in the database.
     *
     * @param notificationUuid The target notification UUID.
     * @return `true` if the notification was deleted successfully, `false` otherwise or no rows were affected.
     */
    suspend fun deleteNotification(notificationUuid: Uuid): Boolean
}
