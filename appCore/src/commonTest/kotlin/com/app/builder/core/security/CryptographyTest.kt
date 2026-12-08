package com.app.builder.core.security

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import com.app.builder.data.serializer.decode
import com.app.builder.data.serializer.encode
import com.app.builder.test.FakeData
import com.app.builder.test.TestCase
import com.app.builder.test.useUnavailableSecretKey

class CryptographyTest: TestCase() {

    /** Verifies that data encrypted with [encrypt] can be decrypted back to the original value. */
    @Test
    fun encryptDecrypt() = runUnitTest {
        assertEquals(
            expected = FakeData.translations,
            actual = decode(value = decrypt(content = encrypt(content = encode(value = FakeData.translations).orEmpty()).orEmpty()).orEmpty())
        )
    }

    /** Verifies that encrypting and decrypting an empty string round trips to an empty string. */
    @Test
    fun encryptDecryptEmptyString() = runUnitTest {
        assertEquals(expected = "", actual = decrypt(content = encrypt(content = "").orEmpty()).orEmpty())
    }

    /** Verifies that [decrypt] returns null on malformed, non-encrypted input instead of throwing. */
    @Test
    fun decryptMalformedContentFailsGracefully() = runUnitTest {
        assertNull(actual = decrypt(content = "not-a-valid-encrypted-payload"))
    }

    /** Verifies that [encrypt] and [decrypt] return null when the secret key cannot be loaded, on the platforms where it can be made unavailable. */
    @Test
    fun encryptAndDecryptFailWithoutSecretKey() = runUnitTest {
        val encrypted = assertNotNull(actual = encrypt(content = "content"))
        if (useUnavailableSecretKey()) {
            assertNull(actual = encrypt(content = "content"))
            assertNull(actual = decrypt(content = encrypted))
        }
    }

    /** Verifies that [hash] produces a non-null result for the given content. */
    @Test
    fun hashing() = runUnitTest {
        assertNotNull(actual = hash(content = "hash"))
    }

    /** Verifies that [hash] is deterministic for the same content and distinct for different content. */
    @Test
    fun hashingIsDeterministicAndDistinct() = runUnitTest {
        val first = hash(content = "hash-content")
        val second = hash(content = "hash-content")
        val different = hash(content = "other-content")

        assertEquals(expected = first, actual = second)
        assertNotEquals(illegal = first, actual = different)
    }

    /** Verifies that [hash] of an empty string is the standard SHA-256 digest of no input. */
    @Test
    fun hashingEmptyString() = runUnitTest {
        assertEquals(expected = "e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855", actual = hash(content = ""))
    }

    /** Verifies that [deriveKey] rejects an empty salt on every platform rather than deriving a weaker, unsalted key. */
    @Test
    fun deriveKeyRejectsEmptySalt() = runUnitTest {
        assertNull(actual = deriveKey(password = "password", salt = ""))
    }

    /** Verifies that [deriveKey] derives the PBKDF2-HMAC-SHA256 key of the password and salt. */
    @Test
    fun deriveKeyMatchesTheReferenceDerivation() = runUnitTest {
        assertEquals(
            expected = "669cfe52482116fda1aa2cbe409b2f56c8e4563752b7a28f6eaab614ee005178",
            actual = deriveKey(password = "password", salt = "salt")
        )
    }
}
