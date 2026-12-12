package com.app.builder.data.database.adapter

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFails
import com.app.builder.core.security.uuid
import com.app.builder.test.TestCase

class UuidColumnAdapterTest: TestCase() {

    /** Verifies that UUIDs are stored as text, decoded back to the same UUID, and that malformed text is rejected. */
    @Test
    fun uuidColumnAdapter() = runUnitTest {
        val uuid = uuid()
        assertEquals(expected = uuid.toString(), actual = UuidColumnAdapter.encode(value = uuid))
        assertEquals(expected = uuid, actual = UuidColumnAdapter.decode(databaseValue = uuid.toString()))

        assertFails { UuidColumnAdapter.decode(databaseValue = "invalid") }
    }
}
