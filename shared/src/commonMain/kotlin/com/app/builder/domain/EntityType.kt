package com.app.builder.domain

import kotlinx.serialization.Serializable

/** Defines the existing entities. */
@Serializable
enum class EntityType {
    CLIENT_FLAG,
    CLIENT_CONFIG,
    SERVER_FLAG,
    SERVER_CONFIG,
    REGISTRY,
    NOTIFICATION,
    TRANSLATION,
    ACCOUNT,
    USER,
    DEVICE_LOCATION,
    NFC,
    CAMERA,
    AUDIO,
    DEVICE_FILE,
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