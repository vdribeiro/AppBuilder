package com.app.builder.data.resource

import kotlin.test.Test
import kotlin.test.assertEquals
import com.app.builder.test.TestCase

class ImageResourceTest: TestCase() {

    /** Verifies that [ImageResource.Launcher] resolves to its expected file path. */
    @Test
    fun imageResource() = runUnitTest {
        assertEquals(expected = "drawable/ic_launcher.png", actual = ImageResource.Launcher.path)
    }
}
