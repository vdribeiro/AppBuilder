package com.app.builder.data.serializer

import kotlin.io.encoding.Base64
import kotlin.uuid.Uuid
import kotlinx.serialization.KSerializer
import kotlinx.serialization.SerializationException
import kotlinx.serialization.descriptors.PrimitiveKind
import kotlinx.serialization.descriptors.PrimitiveSerialDescriptor
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import com.app.builder.data.serializer.CompactHexSerializer.hexToCompact
import com.app.builder.data.serializer.CompactUuidSerializer.toCompact

/** The unpadded URL-safe Base64 compact texts are written in. */
private val compactBase64: Base64 = Base64.UrlSafe.withPadding(option = Base64.PaddingOption.ABSENT)

/** Serializes a [Uuid] as the compact text [toCompact] makes, which takes 22 characters instead of 36. */
object CompactUuidSerializer: KSerializer<Uuid> {
    override val descriptor: SerialDescriptor = PrimitiveSerialDescriptor(serialName = "CompactUuid", kind = PrimitiveKind.STRING)

    override fun serialize(encoder: Encoder, value: Uuid) = encoder.encodeString(value = value.toCompact())

    override fun deserialize(decoder: Decoder): Uuid = decoder.decodeString().compactToUuid() ?: throw SerializationException(message = "Invalid compact UUID")

    /**
     * Converts a UUID to the unpadded URL-safe Base64 of its 16 bytes, which takes 22 characters instead of 36.
     *
     * @receiver The UUID.
     * @return The compact text.
     */
    private fun Uuid.toCompact(): String = compactBase64.encode(source = toByteArray())

    /**
     * Converts a text made by [toCompact] back to its UUID.
     *
     * @receiver The compact text.
     * @return The [Uuid] instance, or null if the receiver isn't the unpadded URL-safe Base64 of 16 bytes.
     */
    private fun String.compactToUuid(): Uuid? = runCatching { Uuid.fromByteArray(byteArray = compactBase64.decode(source = this)) }.getOrNull()
}

/** Serializes a hexadecimal text as the compact text [hexToCompact] makes, which takes two thirds of its characters. A text that isn't hexadecimal can't be serialized. */
object CompactHexSerializer: KSerializer<String> {
    override val descriptor: SerialDescriptor = PrimitiveSerialDescriptor(serialName = "CompactHex", kind = PrimitiveKind.STRING)

    override fun serialize(encoder: Encoder, value: String) = encoder.encodeString(value = value.hexToCompact() ?: throw SerializationException(message = "Invalid hexadecimal text"))

    override fun deserialize(decoder: Decoder): String = decoder.decodeString().compactToHex() ?: throw SerializationException(message = "Invalid compact hexadecimal text")

    /**
     * Converts a hexadecimal text to the unpadded URL-safe Base64 of the bytes it stands for, which takes two thirds of its characters.
     *
     * @receiver The hexadecimal text.
     * @return The compact text, or null if the receiver isn't hexadecimal.
     */
    private fun String.hexToCompact(): String? = runCatching { compactBase64.encode(source = hexToByteArray()) }.getOrNull()

    /**
     * Converts a text made by [hexToCompact] back to its lowercase hexadecimal text.
     *
     * @receiver The compact text.
     * @return The hexadecimal text, or null if the receiver isn't unpadded URL-safe Base64.
     */
    private fun String.compactToHex(): String? = runCatching { compactBase64.decode(source = this).toHexString() }.getOrNull()
}
