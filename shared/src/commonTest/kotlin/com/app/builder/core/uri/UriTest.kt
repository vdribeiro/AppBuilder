package com.app.builder.core.uri

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import com.app.builder.test.TestCase

class UriTest: TestCase() {

    /** Verifies hasUriScheme accepts a text starting with a scheme, and rejects a text without one and a host with a port. */
    @Test
    fun hasUriScheme() = runUnitTest {
        assertTrue(actual = "https://example.com".hasUriScheme())
        assertTrue(actual = "mailto:someone@example.com".hasUriScheme())
        assertTrue(actual = "tel:+351123456789".hasUriScheme())
        assertFalse(actual = "example.com".hasUriScheme())
        assertFalse(actual = "example.com:8080".hasUriScheme())
        assertFalse(actual = "localhost:8080/path".hasUriScheme())
        assertFalse(actual = "".hasUriScheme())
    }

    /** Verifies isUri accepts web addresses with a full host, localhost or an IPv6 address, and other URIs with a scheme and content, and rejects a web address without a full host, a text without a scheme and a URI with whitespace. */
    @Test
    fun isUri() = runUnitTest {
        assertTrue(actual = "https://example.com".isUri())
        assertTrue(actual = "HTTP://example.com:8080/path?query=1#fragment".isUri())
        assertTrue(actual = "http://localhost:8080".isUri())
        assertTrue(actual = "http://[::1]/path".isUri())
        assertTrue(actual = "https://user@example.com".isUri())
        assertTrue(actual = "mailto:someone@example.com".isUri())
        assertTrue(actual = "tel:+351123456789".isUri())
        assertFalse(actual = "https://example".isUri())
        assertFalse(actual = "https://".isUri())
        assertFalse(actual = "https://example.com/a path".isUri())
        assertFalse(actual = "example.com".isUri())
        assertFalse(actual = "mailto:".isUri())
        assertFalse(actual = "mailto:some one".isUri())
        assertFalse(actual = "".isUri())
    }
}
