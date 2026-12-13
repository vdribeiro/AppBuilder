package com.app.builder.ui.navigation.userprofile

import kotlinx.collections.immutable.ImmutableMap
import kotlinx.collections.immutable.persistentMapOf
import com.app.builder.core.config.ClientFlags
import com.app.builder.domain.EntityType

/** Actions supported by the Notification Preferences Screen. */
sealed interface NotificationPreferencesScreenAction {
    /**
     * Shows or hides the notifications of an entity type.
     *
     * @param entityType The entity type.
     * @param shown Whether notifications of [entityType] are shown.
     */
    data class SetShown(val entityType: EntityType, val shown: Boolean): NotificationPreferencesScreenAction
}

/**
 * State of the Notification Preferences Screen.
 *
 * @property shown Whether the notifications of each entity type the current user made a choice for are shown.
 */
data class NotificationPreferencesScreenState(
    val shown: ImmutableMap<EntityType, Boolean> = persistentMapOf(),
)

/** The entity types that send notifications, in the order their switches are shown. */
internal val notificationEntityTypes: List<EntityType> = listOf(
    EntityType.ACCOUNT,
    EntityType.TASK,
    EntityType.TIME_PUNCH,
    EntityType.DEVICE_LOCATION,
    EntityType.BUILDING,
    EntityType.EQUIPMENT,
    EntityType.MATERIAL,
    EntityType.BUILDING_EQUIPMENT,
    EntityType.BUILDING_MATERIAL,
    EntityType.BUILDING_USER,
    EntityType.EQUIPMENT_USER,
)

/**
 * Checks whether the client feature flag of the entity type is on, always for an account.
 *
 * @param flags The client feature flags.
 * @return `true` if the entity type is in use, `false` otherwise.
 */
internal fun EntityType.available(flags: ClientFlags): Boolean = when (this) {
    EntityType.TASK -> flags.tasks
    EntityType.TIME_PUNCH -> flags.timePunches
    EntityType.DEVICE_LOCATION -> flags.deviceLocations
    EntityType.BUILDING -> flags.buildings
    EntityType.EQUIPMENT -> flags.equipments
    EntityType.MATERIAL -> flags.materials
    EntityType.BUILDING_EQUIPMENT -> flags.buildingEquipments
    EntityType.BUILDING_MATERIAL -> flags.buildingMaterials
    EntityType.BUILDING_USER -> flags.buildingUsers
    EntityType.EQUIPMENT_USER -> flags.equipmentUsers
    else -> true
}

/** The translation key of the entity type's name in notifications, also the test tag of its row. */
internal val EntityType.notificationKey: String
    get() = "notification_${name.lowercase()}"
