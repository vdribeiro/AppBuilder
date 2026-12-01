package com.app.builder.core.nfc

import kotlin.uuid.Uuid
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import com.app.builder.domain.EntityType

/**
 * An NFC tag that was read.
 *
 * @property id The tag's serial number, or an empty string if the tag's type exposes none.
 * @property records The [NfcRecord]s decoded from the tag's NDEF message: this app's instructions and the text records.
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
        /** NDEF type name format of an absolute URI, stored in the type field. */
        private const val FORMAT_ABSOLUTE_URI = 3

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
                else -> NfcContent(type = typeName, value = payload.toText())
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

/** A record this app writes to and reads from an NFC tag: an instruction triggered by tapping the tag, or a free-form text. A tag can carry multiple records to combine behaviors. */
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
     * A free-form text, stored on the tag as a standard NDEF text record. Tapping the tag triggers nothing.
     *
     * @property text The text.
     */
    @Serializable
    @SerialName(value = "text")
    data class Text(val text: String): NfcRecord
}