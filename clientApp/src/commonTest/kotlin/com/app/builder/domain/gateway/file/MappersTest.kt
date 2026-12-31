package com.app.builder.domain.gateway.file

import kotlin.test.Test
import kotlin.test.assertEquals
import com.app.builder.core.locale.now
import com.app.builder.test.FakeData
import com.app.builder.test.TestCase

class MappersTest: TestCase() {

    /** Verifies that a file survives a round trip through its database schema, deletion timestamp, size and public switch included. */
    @Test
    fun fileRoundTrip() = runUnitTest {
        assertEquals(expected = FakeData.file, actual = FakeData.file.toFileMetadataSchema().toFileMetadata())

        val deleted = FakeData.file.copy(deletedAt = now(), size = 2048L, public = true)
        assertEquals(expected = deleted, actual = deleted.toFileMetadataSchema().toFileMetadata())
    }
}
