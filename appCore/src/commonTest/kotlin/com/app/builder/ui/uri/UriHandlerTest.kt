package com.app.builder.ui.uri

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import androidx.compose.ui.platform.UriHandler
import com.app.builder.core.devicelocation.mapUri
import com.app.builder.core.devicelocation.webMapUri
import com.app.builder.test.TestCase

class UriHandlerTest: TestCase() {

    /** Verifies that [open] forwards a uri to the handler and reports it opened, and reports a null uri or a handler failure instead of throwing. */
    @Test
    fun openForwardsTheUriAndSwallowsFailures() = runUnitTest {
        val opened = mutableListOf<String>()
        val handler = object: UriHandler {
            override fun openUri(uri: String) {
                if (uri == "fail") error(message = "No handler")
                opened.add(element = uri)
            }
        }

        assertTrue(actual = handler.open(uri = "https://example.com"))
        assertFalse(actual = handler.open(uri = null))
        assertFalse(actual = handler.open(uri = "fail"))

        assertEquals(expected = listOf("https://example.com"), actual = opened)
    }

    /** Verifies that [openMap] opens the map uri of this platform, falls back to the web map when no app opens it and the web map is another uri, and opens nothing without a place. */
    @Test
    fun openMapFallsBackToTheWebMap() = runUnitTest {
        val opened = mutableListOf<String>()
        var failing = setOf<String?>()
        val handler = object: UriHandler {
            override fun openUri(uri: String) {
                if (uri in failing) error(message = "No handler")
                opened.add(element = uri)
            }
        }
        val uri = mapUri(latitude = 41.1579, longitude = -8.6291, address = null)
        val webUri = webMapUri(latitude = 41.1579, longitude = -8.6291, address = null)

        assertTrue(actual = handler.openMap(latitude = 41.1579, longitude = -8.6291, address = null))
        assertFalse(actual = handler.openMap(latitude = null, longitude = null, address = " "))
        assertEquals(expected = listOf(uri), actual = opened.toList())

        opened.clear()
        failing = setOf(uri)
        val fallback = handler.openMap(latitude = 41.1579, longitude = -8.6291, address = null)
        assertEquals(expected = uri != webUri, actual = fallback)
        assertEquals(expected = if (uri == webUri) emptyList() else listOf(webUri), actual = opened.toList())
    }
}
