package com.app.builder.data.storage

import io.ktor.utils.io.ByteReadChannel

/**
 * A [PickedFile] held in memory.
 *
 * @property content The content of the file, or `null` for one that cannot be copied.
 * @param name The name of the file.
 * @param size The size the picker reports.
 */
class FakePickedFile(
    private val content: String? = "abc",
    name: String = "Plan.pdf",
    size: Long? = content?.length?.toLong()
): PickedFile(name = name, contentType = "application/pdf", size = size) {
    override suspend fun copyTo(path: String): Boolean =
        content != null && writeContent(path = path, content = ByteReadChannel(content = content.encodeToByteArray()))
}
