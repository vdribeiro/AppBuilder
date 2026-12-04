package com.app.builder.domain.permission

import kotlin.time.Instant
import kotlin.uuid.Uuid
import kotlinx.serialization.Serializable
import com.app.builder.domain.EntityType
import com.app.builder.domain.Permission
import com.app.builder.domain.grants

/**
 * The authorization state of a user.
 *
 * @property permissions The permissions granted to the user by entity type.
 * @property deletedAt When the account was deleted, or null while it is active.
 */
@Serializable
data class UserAccess(
    val permissions: Map<EntityType, Permission>,
    val deletedAt: Instant?
) {

    /**
     * Gets the user a list of [entityType] rows is narrowed to: none when [permissions] grant [Permission.READ] on [entityType], [userUuid] otherwise.
     *
     * @param userUuid The UUID of the user.
     * @param entityType The entity type of the rows.
     * @return `null` to list the rows of every user, or [userUuid] to list only the user's own.
     */
    fun ownerFilter(userUuid: Uuid, entityType: EntityType): Uuid? =
        userUuid.takeUnless { permissions.grants(entityType = entityType, permission = Permission.READ) }
}
