package com.app.builder.ui.component.image

import kotlin.test.Test
import kotlin.test.assertEquals
import com.app.builder.data.resource.ImageResource
import com.app.builder.test.TestCase
import com.app.builder.ui.core.image.Image

class MappersTest: TestCase() {

    /** Verifies that a local image resource maps to an image with its path and drawable and no address. */
    @Test
    fun localImageResourceToImage() = runUnitTest {
        val expected = Image(url = null, path = ImageResource.Launcher.path, drawable = ImageResource.Launcher.drawable)

        assertEquals(expected = expected, actual = ImageResource.Launcher.toImage())
        assertEquals(expected = "drawable/ic_launcher.png", actual = ImageResource.Launcher.toImage().path)
    }

    /** Verifies that a remote image resource maps to an image with its address and no path or drawable. */
    @Test
    fun remoteImageResourceToImage() = runUnitTest {
        val expected = Image(url = ImageResource.Kotlin.url, path = null, drawable = null)

        assertEquals(expected = expected, actual = ImageResource.Kotlin.toImage())
    }
}
