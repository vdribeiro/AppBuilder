package com.app.builder.domain.notification

import kotlin.time.Instant
import kotlinx.serialization.Serializable
import com.app.builder.core.locale.now
import com.app.builder.domain.EntityType

/**
 * A user's choice of whether the notifications of an entity type are shown.
 *
 * @property entityType The entity type the choice is about.
 * @property shown Whether the notifications of the entity type are shown.
 * @property modifiedAt The timestamp at which the user made the choice.
 */
@Serializable
data class NotificationPreference(
    val entityType: EntityType,
    val shown: Boolean,
    val modifiedAt: Instant = now(),
)

/** Whether the notifications of the entity type are shown while the user made no choice: the entity types that send entity notifications are, the others are not. */
val EntityType.notificationShownByDefault: Boolean
    get() = this in setOf(
        EntityType.ACCOUNT,
        EntityType.TASK,
        EntityType.FILE,
        EntityType.TIME_PUNCH,
        EntityType.DEVICE_LOCATION,
        EntityType.BUILDING,
        EntityType.EQUIPMENT,
        EntityType.MATERIAL,
        EntityType.BUILDING_EQUIPMENT,
        EntityType.BUILDING_MATERIAL,
        EntityType.BUILDING_USER,
        EntityType.EQUIPMENT_USER
    )
