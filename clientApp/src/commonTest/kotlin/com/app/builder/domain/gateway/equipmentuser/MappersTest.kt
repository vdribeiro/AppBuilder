package com.app.builder.domain.gateway.equipmentuser

import kotlin.test.Test
import kotlin.test.assertEquals
import com.app.builder.core.locale.now
import com.app.builder.data.database.EquipmentUserSchema
import com.app.builder.test.FakeData
import com.app.builder.test.TestCase

class MappersTest: TestCase() {

    /** Verifies that an equipment user maps to its database schema with every field kept, deletion timestamp included. */
    @Test
    fun equipmentUserToSchema() = runUnitTest {
        val equipmentUser = FakeData.equipmentUser
        val expected = EquipmentUserSchema(
            uuid = equipmentUser.uuid,
            modifiedAt = equipmentUser.modifiedAt,
            createdAt = equipmentUser.createdAt,
            deletedAt = null,
            equipmentUuid = equipmentUser.equipmentUuid,
            userUuid = equipmentUser.userUuid
        )
        assertEquals(expected = expected, actual = equipmentUser.toEquipmentUserSchema())

        val deleted = equipmentUser.copy(deletedAt = now())
        assertEquals(expected = expected.copy(deletedAt = deleted.deletedAt), actual = deleted.toEquipmentUserSchema())
    }
}
