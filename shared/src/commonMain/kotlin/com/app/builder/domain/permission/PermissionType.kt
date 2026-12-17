package com.app.builder.domain.permission

import kotlinx.serialization.Serializable

/** Defines what an account can be granted a [Permission] on. */
@Serializable
enum class PermissionType {
    CONFIG,
    DESIGN,
    REGISTRY,
    NOTIFICATION,
    TRANSLATION,
    ACCOUNT,
    USER,
    DEVICE_LOCATION,
    NFC,
    TASK,
    TIME_PUNCH,
    FILE,
    EQUIPMENT,
    BUILDING,
    BUILDING_EQUIPMENT,
    MATERIAL,
    BUILDING_MATERIAL,
    BUILDING_USER,
    EQUIPMENT_USER,
}
