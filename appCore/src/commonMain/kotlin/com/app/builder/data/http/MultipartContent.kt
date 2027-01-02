package com.app.builder.data.http

import kotlin.uuid.Uuid
import io.ktor.http.ContentType
import io.ktor.http.content.OutgoingContent
import io.ktor.utils.io.ByteWriteChannel
import io.ktor.utils.io.writeFully

/**
 * A `multipart/form-data` request body with two parts, `metadata` and `content`, written while it is sent.
 *
 * @param json The JSON of the `metadata` part.
 * @param size The size of the `content` part, in bytes.
 * @property onSend Writes the `content` part to the channel.
 */
@PublishedApi
internal class MultipartContent(
    json: String,
    size: Long,
    private val onSend: suspend (ByteWriteChannel) -> Unit
): OutgoingContent.WriteChannelContent() {

    /** The text that separates the parts. */
    private val boundary = Uuid.random().toHexString()

    /** Everything before the bytes of the content. */
    private val start = listOf(
        "--$boundary",
        "Content-Disposition: form-data; name=\"metadata\"",
        "Content-Type: ${ContentType.Application.Json}",
        "Content-Length: ${json.encodeToByteArray().size}",
        "",
        json,
        "--$boundary",
        "Content-Disposition: form-data; name=\"content\"; filename=\"content\"",
        "Content-Type: ${ContentType.Application.OctetStream}",
        "Content-Length: $size",
        "",
        ""
    ).joinToString(separator = "\r\n").encodeToByteArray()

    /** Everything after the bytes of the content. */
    private val end = "\r\n--$boundary--\r\n".encodeToByteArray()

    override val contentType: ContentType = ContentType.MultiPart.FormData.withParameter(name = "boundary", value = boundary)
    override val contentLength: Long = start.size + size + end.size

    override suspend fun writeTo(channel: ByteWriteChannel) {
        channel.writeFully(value = start)
        onSend(channel)
        channel.writeFully(value = end)
    }
}
