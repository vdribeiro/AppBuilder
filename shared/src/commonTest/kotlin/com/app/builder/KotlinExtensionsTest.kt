package com.app.builder

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import com.app.builder.test.TestCase

class KotlinExtensionsTest: TestCase() {

    private enum class Sample { PLAIN, TWO_WORDS }

    /** Verifies toEnumOrNull matches enum constants case-insensitively and returns null for no match. */
    @Test
    fun toEnumOrNull() = runUnitTest {
        assertEquals(expected = Sample.PLAIN, actual = "plain".toEnumOrNull<Sample>())
        assertEquals(expected = Sample.TWO_WORDS, actual = "TWO_WORDS".toEnumOrNull<Sample>())
        assertEquals(expected = Sample.TWO_WORDS, actual = "two words".toEnumOrNull<Sample>())
        assertEquals(expected = Sample.TWO_WORDS, actual = "TWO WORDS".toEnumOrNull<Sample>())

        assertNull(actual = "".toEnumOrNull<Sample>())
        assertNull(actual = "not a sample".toEnumOrNull<Sample>())
    }

    /** Verifies plusOrMinus adds an absent element, removes a present one, and adds into an empty collection. */
    @Test
    fun plusOrMinus() = runUnitTest {
        assertEquals(expected = listOf(1, 2, 3), actual = listOf(1, 2).plusOrMinus(element = 3))
        assertEquals(expected = listOf(1), actual = listOf(1, 2).plusOrMinus(element = 2))
        assertEquals(expected = listOf(1), actual = emptyList<Int>().plusOrMinus(element = 1))
    }

    /** Verifies contentEqualsInConstantTime accepts equal strings and rejects strings differing in content or length. */
    @Test
    fun contentEqualsInConstantTime() = runUnitTest {
        assertTrue(actual = "secret".contentEqualsInConstantTime(other = "secret"))
        assertTrue(actual = "".contentEqualsInConstantTime(other = ""))
        assertFalse(actual = "secret".contentEqualsInConstantTime(other = "secreT"))
        assertFalse(actual = "secret".contentEqualsInConstantTime(other = "secrets"))
    }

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
