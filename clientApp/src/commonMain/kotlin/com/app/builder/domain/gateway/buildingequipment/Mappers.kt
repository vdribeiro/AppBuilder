package com.app.builder.domain.gateway.buildingequipment

import com.app.builder.data.database.BuildingEquipmentSchema
import com.app.builder.domain.buildingequipment.BuildingEquipment

/**
 * Maps a [BuildingEquipment] domain model to a [BuildingEquipmentSchema] entity.
 *
 * @return The corresponding [BuildingEquipmentSchema] instance.
 */
fun BuildingEquipment.toBuildingEquipmentSchema(): BuildingEquipmentSchema = BuildingEquipmentSchema(
    uuid = uuid,
    modifiedAt = modifiedAt,
    createdAt = createdAt,
    deletedAt = deletedAt,
    buildingUuid = buildingUuid,
    equipmentUuid = equipmentUuid
)
