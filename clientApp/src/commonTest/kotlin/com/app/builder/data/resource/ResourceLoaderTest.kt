package com.app.builder.data.resource

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import com.app.builder.domain.translation.decodeTranslations
import com.app.builder.test.TestCase

class ResourceLoaderTest: TestCase() {

    /** Verifies that the bundled translations are loaded as JSON text that decodes into translations, the same text on every load. */
    @Test
    fun loadsTheBundledTranslations() = runUnitTest {
        val content = loadResource(json = JsonResource.Translations)

        assertNotNull(actual = content)
        assertTrue(actual = decodeTranslations(value = content).orEmpty().isNotEmpty())
        assertEquals(expected = content, actual = loadResource(json = JsonResource.Translations))
    }
}
