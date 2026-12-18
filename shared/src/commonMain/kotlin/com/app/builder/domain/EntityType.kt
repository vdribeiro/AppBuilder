package com.app.builder.domain

import kotlinx.serialization.Serializable
import com.app.builder.domain.permission.PermissionType

/**
 * Defines the existing entities.
 *
 * @property permissionType The permission type that grants access to the entity.
 */
@Serializable
enum class EntityType(val permissionType: PermissionType) {
    CLIENT_FLAG(permissionType = PermissionType.CONFIG),
    CLIENT_CONFIG(permissionType = PermissionType.CONFIG),
    SERVER_FLAG(permissionType = PermissionType.CONFIG),
    SERVER_CONFIG(permissionType = PermissionType.CONFIG),
    REGISTRY(permissionType = PermissionType.REGISTRY),
    NOTIFICATION(permissionType = PermissionType.PUSH),
    TRANSLATION(permissionType = PermissionType.TRANSLATION),
    ACCOUNT(permissionType = PermissionType.ACCOUNT),
    ROLE(permissionType = PermissionType.ACCOUNT),
    USER(permissionType = PermissionType.USER),
    DEVICE_LOCATION(permissionType = PermissionType.DEVICE_LOCATION),
    REGISTERED_CODE(permissionType = PermissionType.NFC),
    TASK(permissionType = PermissionType.TASK),
    TIME_PUNCH(permissionType = PermissionType.TIME_PUNCH),
    FILE(permissionType = PermissionType.FILE),
    EQUIPMENT(permissionType = PermissionType.EQUIPMENT),
    BUILDING(permissionType = PermissionType.BUILDING),
    BUILDING_EQUIPMENT(permissionType = PermissionType.BUILDING),
    MATERIAL(permissionType = PermissionType.MATERIAL),
    BUILDING_MATERIAL(permissionType = PermissionType.BUILDING),
    BUILDING_USER(permissionType = PermissionType.BUILDING),
    EQUIPMENT_USER(permissionType = PermissionType.EQUIPMENT)
}
