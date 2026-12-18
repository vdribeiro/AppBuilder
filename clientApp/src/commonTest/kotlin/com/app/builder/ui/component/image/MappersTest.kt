package com.app.builder.ui.component.image

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import com.app.builder.core.platform.OS
import com.app.builder.core.platform.platform
import com.app.builder.data.resource.ImageResource
import com.app.builder.test.TestCase
import com.app.builder.ui.core.image.Image

class MappersTest: TestCase() {

    /** Verifies that a local image resource maps to an image with its path and drawable, and with no address outside Android and iOS. */
    @Test
    fun localImageResourceToImage() = runUnitTest {
        val image = ImageResource.Launcher.toImage()

        assertEquals(expected = "drawable/ic_launcher.png", actual = image.path)
        assertEquals(expected = ImageResource.Launcher.drawable, actual = image.drawable)
        if (platform.os != OS.Android && platform.os != OS.Ios) assertNull(actual = image.url)
    }

    /** Verifies that a remote image resource maps to an image with its address and no path or drawable. */
    @Test
    fun remoteImageResourceToImage() = runUnitTest {
        val expected = Image(url = ImageResource.Kotlin.url, path = null, drawable = null)

        assertEquals(expected = expected, actual = ImageResource.Kotlin.toImage())
    }
}
