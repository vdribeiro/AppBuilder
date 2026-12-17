package com.app.builder.core.nfc

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.uuid.Uuid
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import com.app.builder.NfcInfo
import com.app.builder.data.serializer.decode
import com.app.builder.data.serializer.encode
import com.app.builder.data.serializer.json
import com.app.builder.domain.EntityType
import com.app.builder.test.TestCase

class NfcTagTest: TestCase() {

    /** Verifies that every [NfcRecord] is written with its serial name as the type discriminator, which is the format stored on physical tags. */
    @Test
    fun recordsAreEncodedWithTheirSerialNameAsType() = runUnitTest {
        val records: Map<String, NfcRecord> = mapOf(
            "open" to NfcRecord.Open(entityType = EntityType.TASK),
            "upsert" to NfcRecord.Upsert(entityType = EntityType.TASK),
            "raw" to NfcRecord.Raw(format = NfcRecord.Raw.Format.TEXT, content = "Hello"),
        )

        records.forEach { [type, record] ->
            val encoded = encode<NfcRecord>(value = record).orEmpty()
            assertEquals(expected = type, actual = json.parseToJsonElement(string = encoded).jsonObject["type"]?.jsonPrimitive?.content)
        }
    }

    /** Verifies that every [NfcRecord] variant, with and without an entity UUID, round trips through encoding and decoding. */
    @Test
    fun recordsRoundTrip() = runUnitTest {
        val uuid = Uuid.random()
        val records = listOf(
            NfcRecord.Open(entityType = EntityType.TASK),
            NfcRecord.Open(entityType = EntityType.USER, entityUuid = uuid),
            NfcRecord.Upsert(entityType = EntityType.TASK),
            NfcRecord.Upsert(entityType = EntityType.DEVICE_LOCATION, entityUuid = uuid),
            NfcRecord.Raw(format = NfcRecord.Raw.Format.TEXT, content = "Hello"),
            NfcRecord.Raw(format = NfcRecord.Raw.Format.MIME, mimeType = "application/json", content = "{}"),
        )

        records.forEach { record ->
            assertEquals(expected = record, actual = decode<NfcRecord>(value = encode<NfcRecord>(value = record).orEmpty()))
        }
    }

    /** Verifies that a tag payload written in the stored wire format decodes into the matching record. */
    @Test
    fun wireFormatPayloadDecodesIntoRecord() = runUnitTest {
        val uuid = Uuid.random()

        assertEquals(
            expected = NfcRecord.Upsert(entityType = EntityType.TASK, entityUuid = uuid),
            actual = decode<NfcRecord>(value = """{"type":"upsert","entityType":"TASK","entityUuid":"$uuid"}""")
        )
        assertEquals(
            expected = NfcRecord.Open(entityType = EntityType.USER),
            actual = decode<NfcRecord>(value = """{"type":"open","entityType":"USER"}""")
        )
    }

    /** Verifies that a text record shows its text without the status byte and language code, in UTF-8 and in UTF-16. */
    @Test
    fun textRecordContent() = runUnitTest {
        val utf8 = byteArrayOf(0x02) + "en".encodeToByteArray() + "Olá".encodeToByteArray()
        val utf16 = byteArrayOf(0x82.toByte()) + "en".encodeToByteArray() + byteArrayOf(0x00, 0x48, 0x00, 0x69)

        assertEquals(expected = NfcContent(type = "text", value = "Olá"), actual = NfcContent.from(format = 1, type = "T".encodeToByteArray(), payload = utf8))
        assertEquals(expected = NfcContent(type = "text", value = "Hi"), actual = NfcContent.from(format = 1, type = "T".encodeToByteArray(), payload = utf16))
    }

    /** Verifies that a URI record shows its address with the prefix of its identifier code, and an absolute URI record the address in its type. */
    @Test
    fun uriRecordContent() = runUnitTest {
        val payload = byteArrayOf(0x04) + "example.com".encodeToByteArray()

        assertEquals(expected = NfcContent(type = "uri", value = "https://example.com"), actual = NfcContent.from(format = 1, type = "U".encodeToByteArray(), payload = payload))
        assertEquals(expected = NfcContent(type = "uri", value = "https://example.com"), actual = NfcContent.from(format = 3, type = "https://example.com".encodeToByteArray(), payload = byteArrayOf()))
    }

    /** Verifies that any other record shows under its type, with its text where it is readable and its bytes in hexadecimal otherwise. */
    @Test
    fun otherRecordContent() = runUnitTest {
        val type = "application/json".encodeToByteArray()

        assertEquals(expected = NfcContent(type = "application/json", value = "{\"a\":1}"), actual = NfcContent.from(format = 2, type = type, payload = "{\"a\":1}".encodeToByteArray()))
        assertEquals(expected = NfcContent(type = "application/json", value = "00FF10"), actual = NfcContent.from(format = 2, type = type, payload = byteArrayOf(0x00, 0xFF.toByte(), 0x10)))
    }

    /** Verifies that a login instruction is stored under one letter names with its user and secret in Base64, reads back as it was written, fits the smallest tags with the type of this app's instructions, and can't be stored with a secret that isn't hexadecimal. */
    @Test
    fun loginInstructionIsCompact() = runUnitTest {
        val login = NfcRecord.Login(userUuid = Uuid.parse(uuidString = "0195c2a4-7b3e-7d10-9f41-2c6a8e5b3d77"), secret = "9f2c4a7e1b3d5f60a8c2e4f6b1d3a5c7")

        val content = json.encodeToString<NfcRecord>(value = login)
        assertEquals(expected = """{"type":"login","u":"AZXCpHs-fRCfQSxqjls9dw","s":"nyxKfhs9X2CowuT2sdOlxw"}""", actual = content)
        assertEquals(expected = login, actual = json.decodeFromString<NfcRecord>(string = content))
        assertTrue(actual = 3 + NfcInfo.NFC_ACTION_MIME_TYPE.length + content.length <= 137, message = "${content.length}")

        assertTrue(actual = runCatching { json.encodeToString<NfcRecord>(value = login.copy(secret = "not hexadecimal")) }.isFailure)
        assertTrue(actual = runCatching { json.decodeFromString<NfcRecord>(string = """{"type":"login","u":"short","s":"nyxKfhs9X2CowuT2sdOlxw"}""") }.isFailure)
    }

    /** Verifies that the content of a login instruction shows with its secret masked, while any other instruction, and the same payload under another type, show as they are. */
    @Test
    fun loginInstructionContentMasksTheSecret() = runUnitTest {
        val type = NfcInfo.NFC_ACTION_MIME_TYPE.encodeToByteArray()
        val userUuid = Uuid.random()
        val login = json.encodeToString<NfcRecord>(value = NfcRecord.Login(userUuid = userUuid, secret = "9f2c4a7e1b3d5f60a8c2e4f6b1d3a5c7"))
        val open = json.encodeToString<NfcRecord>(value = NfcRecord.Open(entityType = EntityType.TASK))

        val content = assertNotNull(actual = NfcContent.from(format = 2, type = type, payload = login.encodeToByteArray()))
        assertEquals(expected = login.replace(oldValue = "nyxKfhs9X2CowuT2sdOlxw", newValue = "********"), actual = content.value)
        assertFalse(actual = content.toString().contains(other = "nyxKfhs9X2CowuT2sdOlxw"))

        assertEquals(expected = NfcContent(type = NfcInfo.NFC_ACTION_MIME_TYPE, value = open), actual = NfcContent.from(format = 2, type = type, payload = open.encodeToByteArray()))
        assertEquals(expected = NfcContent(type = NfcInfo.NFC_ACTION_MIME_TYPE, value = "not json"), actual = NfcContent.from(format = 2, type = type, payload = "not json".encodeToByteArray()))
        assertEquals(expected = NfcContent(type = "application/json", value = login), actual = NfcContent.from(format = 2, type = "application/json".encodeToByteArray(), payload = login.encodeToByteArray()))
    }

    /** Verifies that a URI, a text and a mime record convert to a record for any app, and any other record to none. */
    @Test
    fun rawRecord() = runUnitTest {
        val uri = "https://example.com"

        assertEquals(
            expected = NfcRecord.Raw(format = NfcRecord.Raw.Format.URI, content = uri),
            actual = NfcContent.raw(format = 1, type = "U".encodeToByteArray(), payload = byteArrayOf(0x04) + "example.com".encodeToByteArray())
        )
        assertEquals(
            expected = NfcRecord.Raw(format = NfcRecord.Raw.Format.URI, content = uri),
            actual = NfcContent.raw(format = 3, type = uri.encodeToByteArray(), payload = byteArrayOf())
        )
        assertEquals(
            expected = NfcRecord.Raw(format = NfcRecord.Raw.Format.TEXT, content = "Hello"),
            actual = NfcContent.raw(format = 1, type = "T".encodeToByteArray(), payload = byteArrayOf(0x02) + "enHello".encodeToByteArray())
        )
        assertEquals(
            expected = NfcRecord.Raw(format = NfcRecord.Raw.Format.MIME, mimeType = "application/json", content = "{}"),
            actual = NfcContent.raw(format = 2, type = "application/json".encodeToByteArray(), payload = "{}".encodeToByteArray())
        )
        assertNull(actual = NfcContent.raw(format = 4, type = "android.com:pkg".encodeToByteArray(), payload = "com.example".encodeToByteArray()))
        assertNull(actual = NfcContent.raw(format = 0, type = byteArrayOf(), payload = byteArrayOf()))
    }

    /** Verifies that a text for any app is valid once its content is not blank, whatever its mime type, and a link only once it is a valid URI. */
    @Test
    fun rawRecordContentValidity() = runUnitTest {
        assertTrue(actual = NfcRecord.Raw(format = NfcRecord.Raw.Format.TEXT, mimeType = "json", content = "Hello").valid)
        listOf(
            "https://example.com",
            "http://example.com:8080/path?query=1#fragment",
            "HTTPS://sub.example.co.uk",
            "https://localhost:3000",
            "https://[::1]/",
            "mailto:someone@example.com",
            "tel:+351912345678",
            "com.example.app:open",
        ).forEach { assertTrue(actual = NfcRecord.Raw(format = NfcRecord.Raw.Format.URI, content = it).valid, message = it) }
        listOf(
            " ",
            "example.com",
            "https://example",
            "https://exa mple.com",
            "https://",
            "https://example.com:123456",
            "mailto:",
            "hello world",
        ).forEach { assertFalse(actual = NfcRecord.Raw(format = NfcRecord.Raw.Format.URI, content = it).valid, message = it) }
    }

    /** Verifies that a link record is trimmed and gets `https://` in front only when it has no scheme. */
    @Test
    fun uriRecordScheme() = runUnitTest {
        mapOf(
            " example.com " to "https://example.com",
            "localhost:3000" to "https://localhost:3000",
            "http://example.com" to "http://example.com",
            "mailto:someone@example.com" to "mailto:someone@example.com",
            "" to "",
        ).forEach { [address, content] ->
            assertEquals(expected = NfcRecord.Raw(format = NfcRecord.Raw.Format.URI, content = content), actual = NfcRecord.Raw.uri(address = address), message = address)
        }
    }

    /** Verifies that a mime record needs a mime type with a major and a minor part. */
    @Test
    fun rawRecordMimeTypeValidity() = runUnitTest {
        listOf("", "json", "application/", "/json", "application/a b").forEach { mimeType ->
            val record = NfcRecord.Raw(format = NfcRecord.Raw.Format.MIME, mimeType = mimeType, content = "Hello")
            assertFalse(actual = record.mimeTypeValid, message = mimeType)
            assertFalse(actual = record.valid, message = mimeType)
        }
        assertTrue(actual = NfcRecord.Raw(format = NfcRecord.Raw.Format.MIME, mimeType = "application/json", content = "Hello").valid)
    }

    /** Verifies that a mime record of this app's mime type needs a valid instruction as content. */
    @Test
    fun rawRecordInstructionValidity() = runUnitTest {
        val invalid = NfcRecord.Raw(format = NfcRecord.Raw.Format.MIME, mimeType = NfcInfo.NFC_ACTION_MIME_TYPE, content = "Hello")
        val valid = invalid.copy(content = """{"type":"open","entityType":"REGISTRY"}""")

        assertTrue(actual = invalid.mimeTypeValid)
        assertFalse(actual = invalid.contentValid)
        assertFalse(actual = invalid.valid)
        assertTrue(actual = valid.valid)
    }

    /** Verifies that an empty record has no content. */
    @Test
    fun emptyRecordContent() = runUnitTest {
        assertNull(actual = NfcContent.from(format = 0, type = byteArrayOf(), payload = byteArrayOf()))
    }

    /** Verifies that a payload with an unknown record type decodes to null instead of throwing. */
    @Test
    fun unknownRecordTypeDecodesToNull() = runUnitTest {
        assertNull(actual = decode<NfcRecord>(value = """{"type":"delete","entityType":"TASK"}"""))
    }
}
