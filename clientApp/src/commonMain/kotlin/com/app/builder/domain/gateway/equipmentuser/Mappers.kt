package com.app.builder.domain.gateway.equipmentuser

import com.app.builder.data.database.EquipmentUserSchema
import com.app.builder.domain.equipmentuser.EquipmentUser

/**
 * Maps a [EquipmentUser] domain model to a [EquipmentUserSchema] entity.
 *
 * @return The corresponding [EquipmentUserSchema] instance.
 */
fun EquipmentUser.toEquipmentUserSchema(): EquipmentUserSchema = EquipmentUserSchema(
    uuid = uuid,
    modifiedAt = modifiedAt,
    deletedAt = deletedAt,
    equipmentUuid = equipmentUuid,
    userUuid = userUuid
)
