package com.app.builder.data.database

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlinx.coroutines.flow.first
import com.app.builder.test.TestCase

class DatabaseOwnershipTest: TestCase() {

    /** Verifies that this instance owns the database once it takes it. */
    @Test
    fun takingTheDatabaseOwnsIt() = runUnitTest {
        DatabaseOwnership.take()

        assertEquals(expected = true, actual = DatabaseOwnership.owned.first { it != null })
    }
}
