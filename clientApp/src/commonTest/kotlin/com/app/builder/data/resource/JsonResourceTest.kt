package com.app.builder.data.resource

import kotlin.test.Test
import kotlin.test.assertEquals
import com.app.builder.test.TestCase

class JsonResourceTest: TestCase() {

    /** Verifies that [JsonResource.Translations] resolves to its expected file path. */
    @Test
    fun jsonResource() = runUnitTest {
        assertEquals(expected = "files/translations.json", actual = JsonResource.Translations.path)
    }
}
