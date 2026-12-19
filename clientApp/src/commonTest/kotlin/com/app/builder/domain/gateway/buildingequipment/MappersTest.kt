package com.app.builder.domain.gateway.buildingequipment

import kotlin.test.Test
import kotlin.test.assertEquals
import com.app.builder.core.locale.now
import com.app.builder.data.database.BuildingEquipmentSchema
import com.app.builder.test.FakeData
import com.app.builder.test.TestCase

class MappersTest: TestCase() {

    /** Verifies that a building equipment maps to its database schema with every field kept, deletion timestamp included. */
    @Test
    fun buildingEquipmentToSchema() = runUnitTest {
        val buildingEquipment = FakeData.buildingEquipment
        val expected = BuildingEquipmentSchema(
            uuid = buildingEquipment.uuid,
            modifiedAt = buildingEquipment.modifiedAt,
            createdAt = buildingEquipment.createdAt,
            deletedAt = null,
            buildingUuid = buildingEquipment.buildingUuid,
            equipmentUuid = buildingEquipment.equipmentUuid
        )
        assertEquals(expected = expected, actual = buildingEquipment.toBuildingEquipmentSchema())

        val deleted = buildingEquipment.copy(deletedAt = now())
        assertEquals(expected = expected.copy(deletedAt = deleted.deletedAt), actual = deleted.toBuildingEquipmentSchema())
    }
}
