package com.app.builder.domain.gateway.buildinguser

import kotlin.test.Test
import kotlin.test.assertEquals
import com.app.builder.core.locale.now
import com.app.builder.data.database.BuildingUserSchema
import com.app.builder.test.FakeData
import com.app.builder.test.TestCase

class MappersTest: TestCase() {

    /** Verifies that a building user maps to its database schema with every field kept, deletion timestamp included. */
    @Test
    fun buildingUserToSchema() = runUnitTest {
        val buildingUser = FakeData.buildingUser
        val expected = BuildingUserSchema(
            uuid = buildingUser.uuid,
            modifiedAt = buildingUser.modifiedAt,
            createdAt = buildingUser.createdAt,
            deletedAt = null,
            buildingUuid = buildingUser.buildingUuid,
            userUuid = buildingUser.userUuid
        )
        assertEquals(expected = expected, actual = buildingUser.toBuildingUserSchema())

        val deleted = buildingUser.copy(deletedAt = now())
        assertEquals(expected = expected.copy(deletedAt = deleted.deletedAt), actual = deleted.toBuildingUserSchema())
    }
}
