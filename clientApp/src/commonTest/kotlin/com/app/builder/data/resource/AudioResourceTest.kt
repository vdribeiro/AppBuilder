package com.app.builder.data.resource

import kotlin.test.Test
import kotlin.test.assertEquals
import com.app.builder.test.TestCase

class AudioResourceTest: TestCase() {

    /** Verifies that [AudioResource.Rush] resolves to its expected file path. */
    @Test
    fun audioResource() = runUnitTest {
        assertEquals(expected = "tracks/rush.mp3", actual = AudioResource.Rush.path)
    }
}
