package com.app.builder.domain.gateway.buildingmaterial

import kotlin.test.Test
import kotlin.test.assertEquals
import com.app.builder.core.locale.now
import com.app.builder.data.database.BuildingMaterialSchema
import com.app.builder.test.FakeData
import com.app.builder.test.TestCase
import database.GetBuildingsOfMaterial
import database.GetMaterialsInBuilding

class MappersTest: TestCase() {

    /** Verifies that a building material maps to its database schema with every field kept, deletion timestamp and quantity included. */
    @Test
    fun buildingMaterialToSchema() = runUnitTest {
        val buildingMaterial = FakeData.buildingMaterial
        val expected = BuildingMaterialSchema(
            uuid = buildingMaterial.uuid,
            modifiedAt = buildingMaterial.modifiedAt,
            createdAt = buildingMaterial.createdAt,
            deletedAt = null,
            buildingUuid = buildingMaterial.buildingUuid,
            materialUuid = buildingMaterial.materialUuid,
            quantity = buildingMaterial.quantity
        )
        assertEquals(expected = expected, actual = buildingMaterial.toBuildingMaterialSchema())

        val deleted = buildingMaterial.copy(deletedAt = now(), quantity = 7)
        assertEquals(expected = expected.copy(deletedAt = deleted.deletedAt, quantity = 7), actual = deleted.toBuildingMaterialSchema())
    }

    /** Verifies that a row of the materials in a building maps to the material and its quantity, deletion timestamp included. */
    @Test
    fun materialsInBuildingRowToMaterialInBuilding() = runUnitTest {
        val material = FakeData.material.copy(deletedAt = now())
        val row = GetMaterialsInBuilding(
            uuid = material.uuid,
            modifiedAt = material.modifiedAt,
            createdAt = material.createdAt,
            deletedAt = material.deletedAt,
            name = material.name,
            description = material.description,
            quantity = 3
        )

        assertEquals(expected = MaterialInBuilding(material = material, quantity = 3), actual = row.toMaterialInBuilding())
    }

    /** Verifies that a row of the buildings of a material maps to the building and its quantity, deletion timestamp and missing coordinates included. */
    @Test
    fun buildingsOfMaterialRowToBuildingOfMaterial() = runUnitTest {
        listOf(FakeData.building, FakeData.building.copy(deletedAt = now(), latitude = null, longitude = null)).forEach { building ->
            val row = GetBuildingsOfMaterial(
                uuid = building.uuid,
                modifiedAt = building.modifiedAt,
                createdAt = building.createdAt,
                deletedAt = building.deletedAt,
                name = building.name,
                description = building.description,
                address = building.address,
                latitude = building.latitude,
                longitude = building.longitude,
                quantity = 3
            )

            assertEquals(expected = BuildingOfMaterial(building = building, quantity = 3), actual = row.toBuildingOfMaterial())
        }
    }
}
