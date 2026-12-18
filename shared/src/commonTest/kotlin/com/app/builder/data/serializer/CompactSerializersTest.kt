package com.app.builder.data.serializer

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.uuid.Uuid
import com.app.builder.core.security.uuid
import com.app.builder.test.TestCase

class CompactSerializersTest: TestCase() {

    /** Verifies a UUID is written as 22 characters of text and read back as the same UUID. */
    @Test
    fun compactUuid() = runUnitTest {
        val uuid = uuid()
        val encoded = assertNotNull(actual = encode(serializer = CompactUuidSerializer, value = uuid))

        assertEquals(expected = 22, actual = encoded.removeSurrounding(delimiter = "\"").length)
        assertEquals(expected = uuid, actual = decode(serializer = CompactUuidSerializer, value = encoded))
        assertEquals(expected = "\"AAAAAAAAAAAAAAAAAAAAAA\"", actual = encode(serializer = CompactUuidSerializer, value = Uuid.NIL))
    }

    /** Verifies a text that isn't the compact form of 16 bytes is not read as a UUID. */
    @Test
    fun compactUuidRejectsInvalidText() = runUnitTest {
        assertNull(actual = decode(serializer = CompactUuidSerializer, value = "\"AAAA\""))
        assertNull(actual = decode(serializer = CompactUuidSerializer, value = "\"not base64 !!\""))
    }

    /** Verifies a hexadecimal text is written in two thirds of its characters and read back in lowercase. */
    @Test
    fun compactHex() = runUnitTest {
        val encoded = assertNotNull(actual = encode(serializer = CompactHexSerializer, value = "04A1B2C3D4E5"))

        assertEquals(expected = "\"BKGyw9Tl\"", actual = encoded)
        assertEquals(expected = "04a1b2c3d4e5", actual = decode(serializer = CompactHexSerializer, value = encoded))
    }

    /** Verifies a text that isn't hexadecimal is not written, and one that isn't the compact form is not read. */
    @Test
    fun compactHexRejectsInvalidText() = runUnitTest {
        assertNull(actual = encode(serializer = CompactHexSerializer, value = "not hex"))
        assertNull(actual = decode(serializer = CompactHexSerializer, value = "\"not base64 !!\""))
    }
}
