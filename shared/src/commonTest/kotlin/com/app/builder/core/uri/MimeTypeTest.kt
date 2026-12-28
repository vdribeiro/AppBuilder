package com.app.builder.core.uri

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import com.app.builder.test.TestCase

class MimeTypeTest: TestCase() {

    /** Verifies isMimeType accepts a type with a major and a minor part, and rejects a type without one of them, with more parts or with whitespace. */
    @Test
    fun isMimeType() = runUnitTest {
        assertTrue(actual = "application/json".isMimeType())
        assertTrue(actual = "application/vnd.example+json".isMimeType())
        assertFalse(actual = "application".isMimeType())
        assertFalse(actual = "application/".isMimeType())
        assertFalse(actual = "/json".isMimeType())
        assertFalse(actual = "application/json/extra".isMimeType())
        assertFalse(actual = "application /json".isMimeType())
        assertFalse(actual = "".isMimeType())
    }
}
