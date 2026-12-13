package com.app.builder.domain.route

import kotlin.uuid.Uuid
import io.ktor.server.application.ApplicationCall
import com.app.builder.core.security.toUuid
import com.app.builder.data.http.Header
import com.app.builder.domain.EntityType
import com.app.builder.domain.usecase.notification.Author
import com.app.builder.domain.usecase.notification.NotificationsUseCases

/**
 * Saves a notification about an entity written by the request, made by the request's [Author].
 * Its title is the translation key `notification_<entity type>`.
 *
 * @receiver [ApplicationCall] The context of the call.
 * @param notificationsUseCases The use cases saving the notification.
 * @param entityType The type of the entity.
 * @param entityUuid The UUID of the entity.
 * @param ownerUuid The UUID of the user that owns the entity, or `null` when the entity has no owner.
 * @param description The translation key of the description, `notification_<entity type>_updated` by default.
 * @return The result of [NotificationsUseCases.saveNotification].
 */
suspend fun ApplicationCall.saveNotification(
    notificationsUseCases: NotificationsUseCases,
    entityType: EntityType,
    entityUuid: Uuid,
    ownerUuid: Uuid? = null,
    description: String = "notification_${entityType.name.lowercase()}_updated"
): Boolean = notificationsUseCases.saveNotification(
    title = "notification_${entityType.name.lowercase()}",
    description = description,
    entityType = entityType,
    entityUuid = entityUuid,
    ownerUuid = ownerUuid,
    author = toAuthor()
)

/**
 * Reads the user and device that made the request, from the JWT payload and the device header.
 *
 * @receiver [ApplicationCall] The context of the call.
 * @return The [Author] of the request, or `null` if the call is unauthenticated or has no valid device header.
 */
private fun ApplicationCall.toAuthor(): Author? {
    val userUuid = getJwtPayload()?.subject?.toUuid() ?: return null
    val deviceUuid = getHeaderMap()[Header.DeviceUuid.header]?.toUuid() ?: return null
    return Author(userUuid = userUuid, deviceUuid = deviceUuid)
}
