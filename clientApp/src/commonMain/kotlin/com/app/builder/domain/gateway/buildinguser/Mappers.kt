package com.app.builder.domain.gateway.buildinguser

import com.app.builder.data.database.BuildingUserSchema
import com.app.builder.domain.buildinguser.BuildingUser

/**
 * Maps a [BuildingUser] domain model to a [BuildingUserSchema] entity.
 *
 * @return The corresponding [BuildingUserSchema] instance.
 */
fun BuildingUser.toBuildingUserSchema(): BuildingUserSchema = BuildingUserSchema(
    uuid = uuid,
    modifiedAt = modifiedAt,
    createdAt = createdAt,
    deletedAt = deletedAt,
    buildingUuid = buildingUuid,
    userUuid = userUuid
)
