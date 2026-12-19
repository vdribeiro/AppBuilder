package com.app.builder.domain.gateway.building

import com.app.builder.data.database.BuildingSchema
import com.app.builder.domain.building.Building

/**
 * Maps a [BuildingSchema] entity to a [Building] domain model.
 *
 * @return The corresponding [Building] instance.
 */
fun BuildingSchema.toBuilding(): Building = Building(
    uuid = uuid,
    modifiedAt = modifiedAt,
    createdAt = createdAt,
    deletedAt = deletedAt,
    name = name,
    description = description,
    address = address,
    latitude = latitude,
    longitude = longitude
)

/**
 * Maps a [Building] domain model to a [BuildingSchema] entity.
 *
 * @return The corresponding [BuildingSchema] instance.
 */
fun Building.toBuildingSchema(): BuildingSchema = BuildingSchema(
    uuid = uuid,
    modifiedAt = modifiedAt,
    createdAt = createdAt,
    deletedAt = deletedAt,
    name = name,
    description = description,
    address = address,
    latitude = latitude,
    longitude = longitude
)
