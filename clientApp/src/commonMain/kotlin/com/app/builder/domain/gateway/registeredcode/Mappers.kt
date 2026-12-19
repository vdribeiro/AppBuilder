package com.app.builder.domain.gateway.registeredcode

import com.app.builder.data.database.RegisteredCodeSchema
import com.app.builder.domain.registeredcode.RegisteredCode

/**
 * Maps a [RegisteredCodeSchema] entity to a [RegisteredCode] domain model.
 *
 * @return The corresponding [RegisteredCode] instance.
 */
fun RegisteredCodeSchema.toRegisteredCode(): RegisteredCode = RegisteredCode(
    uuid = uuid,
    modifiedAt = modifiedAt,
    createdAt = createdAt,
    deletedAt = deletedAt,
    type = type,
    identifier = identifier,
    instruction = instruction,
    entityType = entityType,
    entityUuid = entityUuid,
    latitude = latitude,
    longitude = longitude,
)

/**
 * Maps a [RegisteredCode] domain model to a [RegisteredCodeSchema] entity.
 *
 * @return The corresponding [RegisteredCodeSchema] instance.
 */
fun RegisteredCode.toRegisteredCodeSchema(): RegisteredCodeSchema = RegisteredCodeSchema(
    uuid = uuid,
    modifiedAt = modifiedAt,
    createdAt = createdAt,
    deletedAt = deletedAt,
    type = type,
    identifier = identifier,
    instruction = instruction,
    entityType = entityType,
    entityUuid = entityUuid,
    latitude = latitude,
    longitude = longitude,
)
