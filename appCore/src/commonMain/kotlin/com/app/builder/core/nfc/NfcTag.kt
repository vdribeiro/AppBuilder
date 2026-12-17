package com.app.builder.core.nfc

import kotlin.uuid.Uuid
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import com.app.builder.NfcInfo
import com.app.builder.data.serializer.CompactHexSerializer
import com.app.builder.data.serializer.CompactUuidSerializer
import com.app.builder.data.serializer.json
import com.app.builder.domain.EntityType

/**
 * An NFC tag that was read.
 *
 * @property id The tag's serial number, or an empty string if the tag's type exposes none.
 * @property records The [NfcRecord]s decoded from the tag's NDEF message: this app's instructions and the URI, text and mime records.
 * @property contents The non-empty records of the tag's NDEF message, as text.
 * @property technologies The technologies of the tag, empty if its type isn't recognized.
 * @property size The maximum size of the tag's NDEF message in bytes, or null if the tag doesn't report it.
 * @property writable Whether the tag can be written to, or null if the tag doesn't report it.
 * @property passwordProtected Whether writing to the tag requires a password, or null if it can't be determined.
 */
data class NfcTag(
    val id: String,
    val records: List<NfcRecord>,
    val contents: List<NfcContent> = emptyList(),
    val technologies: List<String> = emptyList(),
    val size: Int? = null,
    val writable: Boolean? = null,
    val passwordProtected: Boolean? = null,
)

/**
 * A record of a tag's NDEF message, as text.
 *
 * @property type The type of the record: `text`, `uri`, a mime type or the type name stored in the record.
 * @property value The content of the record: the text of a text record, the address of a URI record, and the payload of any other record as text where it is readable, in uppercase hexadecimal otherwise.
 */
data class NfcContent(val type: String, val value: String) {

    companion object {
        /** NDEF type name format of an empty record. */
        private const val FORMAT_EMPTY = 0
        /** NDEF type name format of an NFC Forum well-known type. */
        private const val FORMAT_WELL_KNOWN = 1
        /** NDEF type name format of a payload under a mime type. */
        private const val FORMAT_MEDIA = 2
        /** NDEF type name format of an absolute URI, stored in the type field. */
        private const val FORMAT_ABSOLUTE_URI = 3
        /** Shown in place of the secret of a login instruction. */
        private const val SECRET_MASK = "********"
        /** The name a login instruction stores its secret under. */
        private const val SECRET_NAME = "s"

        /** The URI prefixes of an NFC Forum URI record, indexed by its identifier code. */
        private val uriPrefixes = listOf(
            "", "http://www.", "https://www.", "http://", "https://", "tel:", "mailto:", "ftp://anonymous:anonymous@", "ftp://ftp.", "ftps://",
            "sftp://", "smb://", "nfs://", "ftp://", "dav://", "news:", "telnet://", "imap:", "rtsp://", "urn:",
            "pop:", "sip:", "sips:", "tftp:", "btspp://", "btl2cap://", "btgoep://", "tcpobex://", "irdaobex://", "file://",
            "urn:epc:id:", "urn:epc:tag:", "urn:epc:pat:", "urn:epc:raw:", "urn:epc:", "urn:nfc:",
        )

        /**
         * Converts the fields of an NDEF record to a [NfcContent].
         *
         * @param format The type name format of the record.
         * @param type The type field of the record.
         * @param payload The payload of the record.
         * @return The [NfcContent], or null for an empty record.
         */
        internal fun from(format: Int, type: ByteArray, payload: ByteArray): NfcContent? {
            val typeName = type.decodeToString()
            return when (format) {
                FORMAT_EMPTY -> null
                FORMAT_WELL_KNOWN if typeName == "T" && payload.isNotEmpty() -> NfcContent(type = "text", value = payload.toRecordText())
                FORMAT_WELL_KNOWN if typeName == "U" && payload.isNotEmpty() -> NfcContent(
                    type = "uri",
                    value = uriPrefixes.getOrNull(index = payload[0].toInt()).orEmpty() + payload.copyOfRange(fromIndex = 1, toIndex = payload.size).decodeToString()
                )

                FORMAT_ABSOLUTE_URI -> NfcContent(type = "uri", value = typeName)
                FORMAT_MEDIA if typeName == NfcInfo.NFC_ACTION_MIME_TYPE -> NfcContent(type = typeName, value = payload.toText().maskSecret())
                else -> NfcContent(type = typeName, value = payload.toText())
            }
        }

        /**
         * Converts the fields of an NDEF record to a [NfcRecord.Raw].
         *
         * @param format The type name format of the record.
         * @param type The type field of the record.
         * @param payload The payload of the record.
         * @return The [NfcRecord.Raw], or null for a record that is not a URI, a text or a mime record.
         */
        internal fun raw(format: Int, type: ByteArray, payload: ByteArray): NfcRecord.Raw? {
            val content = from(format = format, type = type, payload = payload) ?: return null
            val wellKnown = format == FORMAT_WELL_KNOWN
            return when {
                format == FORMAT_MEDIA -> NfcRecord.Raw(format = NfcRecord.Raw.Format.MIME, mimeType = content.type, content = content.value)
                format == FORMAT_ABSOLUTE_URI || wellKnown && content.type == "uri" -> NfcRecord.Raw(format = NfcRecord.Raw.Format.URI, content = content.value)
                wellKnown && content.type == "text" -> NfcRecord.Raw(format = NfcRecord.Raw.Format.TEXT, content = content.value)
                else -> null
            }
        }

        /**
         * Reads the text of an NFC Forum text record payload, after its status byte and language code, as UTF-8 or UTF-16 according to the status byte.
         *
         * @return The text of the record.
         */
        private fun ByteArray.toRecordText(): String {
            val status = this[0].toInt()
            val text = copyOfRange(fromIndex = (1 + (status and 0x3F)).coerceAtMost(maximumValue = size), toIndex = size)
            return if (status and 0x80 == 0) text.decodeToString() else CharArray(size = text.size / 2) { index ->
                (((text[index * 2].toInt() and 0xFF) shl 8) or (text[index * 2 + 1].toInt() and 0xFF)).toChar()
            }.concatToString()
        }

        /**
         * Masks the secret of this instruction, if it is a [NfcRecord.Login].
         *
         * @return The instruction with its secret replaced by [SECRET_MASK], or this text for any other instruction and for a text that is no instruction.
         */
        private fun String.maskSecret(): String {
            if (runCatching { json.decodeFromString<NfcRecord>(string = this) }.getOrNull() !is NfcRecord.Login) return this
            val instruction = runCatching { json.parseToJsonElement(string = this).jsonObject }.getOrNull() ?: return this
            return JsonObject(content = instruction + (SECRET_NAME to JsonPrimitive(value = SECRET_MASK))).toString()
        }

        /**
         * Converts these bytes to text.
         *
         * @return The UTF-8 text of these bytes where they are printable text, their uppercase hexadecimal otherwise.
         */
        private fun ByteArray.toText(): String = runCatching { decodeToString(throwOnInvalidSequence = true) }
            .getOrNull()
            ?.takeIf { text -> text.none { it.isISOControl() && !it.isWhitespace() } }
            ?: joinToString(separator = "") { byte -> (byte.toInt() and 0xFF).toString(radix = 16).padStart(length = 2, padChar = '0').uppercase() }
    }
}

/** A mime type with a major and a minor part. */
private val mimeTypePattern: Regex = Regex(pattern = "[^\\s/]+/[^\\s/]+")

/** The scheme at the start of a URI, not followed by a digit so that a host with a port has none. */
private val uriSchemePattern: Regex = Regex(pattern = "^[A-Za-z][A-Za-z0-9+.-]*:(?!\\d)")

/** A web address: a scheme, then a host with at least two labels, `localhost` or an IPv6 address, an optional port and an optional path, query or fragment. */
private val webUriPattern: Regex = Regex(pattern = "^[A-Za-z]+://([^/?#@\\s]*@)?(localhost|\\[[0-9A-Fa-f:.]+]|[A-Za-z0-9-]+(\\.[A-Za-z0-9-]+)+)(:\\d{1,5})?([/?#]\\S*)?$")

/** Any other URI: a scheme followed by at least one character, without whitespace. */
private val otherUriPattern: Regex = Regex(pattern = "^[A-Za-z][A-Za-z0-9+.-]*:\\S+$")

/** A record this app writes to and reads from an NFC tag: an instruction triggered by tapping the tag, or a record. A tag can carry multiple records to combine behaviors. */
@Serializable
sealed interface NfcRecord {

    /**
     * Navigates to the [entityType] list screen if [entityUuid] is null, or its detail screen otherwise.
     *
     * @property entityType The domain type of the entity.
     * @property entityUuid The unique UUID of the entity.
     */
    @Serializable
    @SerialName(value = "open")
    data class Open(
        val entityType: EntityType,
        val entityUuid: Uuid? = null
    ): NfcRecord

    /**
     * Inserts a new [entityType] or updates the existing one.
     *
     * @property entityType The domain type of the entity.
     * @property entityUuid The unique UUID of the entity.
     */
    @Serializable
    @SerialName(value = "upsert")
    data class Upsert(
        val entityType: EntityType,
        val entityUuid: Uuid? = null
    ): NfcRecord

    /**
     * Logs in to the account of a user.
     * It is stored compactly, to fit the smallest tags: under one letter names, with [userUuid] and [secret] as the texts [CompactUuidSerializer] and [CompactHexSerializer] make.
     *
     * @property userUuid The unique identifier of the user the account belongs to.
     * @property secret The secret of the tag of the account, in hexadecimal.
     */
    @Serializable
    @SerialName(value = "login")
    data class Login(
        @SerialName(value = "u")
        @Serializable(with = CompactUuidSerializer::class)
        val userUuid: Uuid,
        @SerialName(value = "s")
        @Serializable(with = CompactHexSerializer::class)
        val secret: String
    ): NfcRecord {
        /**
         * Returns a string representation of the record with the secret masked.
         *
         * @return A sanitized string excluding the raw secret value.
         */
        override fun toString(): String = "Login(userUuid=$userUuid, secret=********)"
    }

    /**
     * A record for any app, stored on the tag as the standard NDEF record of its [format]. Tapping the tag triggers nothing in this app.
     *
     * @property format The format of the record.
     * @property mimeType The mime type of a [Format.MIME] record, empty for the other formats.
     * @property content The address of a [Format.URI] record, the text of a [Format.TEXT] record or the payload of a [Format.MIME] record as text. A payload read from a tag that is not readable text is in uppercase hexadecimal.
     */
    @Serializable
    @SerialName(value = "raw")
    data class Raw(
        val format: Format,
        val mimeType: String = "",
        val content: String
    ): NfcRecord {

        /** Whether [mimeType] can be written: always for a format other than [Format.MIME], a type with a major and a minor part otherwise. */
        val mimeTypeValid: Boolean
            get() = format != Format.MIME || mimeTypePattern.matches(input = mimeType)

        /** Whether [content] can be written: not blank, a valid URI for a [Format.URI] record, and a valid instruction for a record of this app's mime type. */
        val contentValid: Boolean
            get() = when {
                content.isBlank() -> false
                format == Format.URI -> when (content.substringBefore(delimiter = ':').lowercase()) {
                    "http", "https" -> webUriPattern.matches(input = content)
                    else -> otherUriPattern.matches(input = content)
                }

                format == Format.MIME && mimeType == NfcInfo.NFC_ACTION_MIME_TYPE -> runCatching { json.decodeFromString<NfcRecord>(string = content) }.isSuccess
                else -> true
            }

        /** Whether the record can be written: [mimeTypeValid] and [contentValid]. */
        val valid: Boolean
            get() = mimeTypeValid && contentValid

        companion object {
            /**
             * Creates a [Format.URI] record of [address], trimmed, with `https://` in front when it has no scheme.
             *
             * @param address The address to link to.
             * @return The [Format.URI] record.
             */
            fun uri(address: String): Raw {
                val trimmed = address.trim()
                val content = if (trimmed.isEmpty() || uriSchemePattern.containsMatchIn(input = trimmed)) trimmed else "https://$trimmed"
                return Raw(format = Format.URI, content = content)
            }
        }

        /** The formats of a [Raw] record. */
        enum class Format {
            /** A URI: a web address or a link another app handles. */
            URI,
            /** A text. */
            TEXT,
            /** A payload under a mime type, delivered to the app that handles the type. */
            MIME
        }
    }
}