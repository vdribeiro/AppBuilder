package com.app.builder.data.storage

import io.ktor.utils.io.ByteReadChannel

/**
 * Saves [content] to a file, or throws on error.
 *
 * @param path The absolute path of the file.
 * @param content The text to save.
 */
internal expect suspend fun savePlatformText(path: String, content: String)

/**
 * Saves [content] under [path], which stays as it was when the write is interrupted, or throws on error.
 *
 * @param path The absolute path of the content.
 * @param content The content to save.
 */
internal expect suspend fun writePlatformContent(path: String, content: ByteReadChannel)

/**
 * Loads the text of a file.
 *
 * @param path The absolute path of the file.
 * @return The text, or `null` if the file does not exist, or throw on error.
 */
internal expect suspend fun loadPlatformText(path: String): String?

/**
 * Reads a content in chunks, or throws on error, including when there is none.
 *
 * @param path The absolute path of the content.
 * @param onChunk Invoked with each chunk, in order.
 */
internal expect suspend fun readPlatformContent(path: String, onChunk: suspend (ByteArray) -> Unit)

/**
 * Lists every file held under [path], including the ones in its subdirectories.
 *
 * @param path The absolute path of the directory.
 * @return The files found, or throw on error.
 */
internal expect suspend fun listPlatformFiles(path: String): List<DeviceFile>

/**
 * Gets the size of a content.
 *
 * @param path The absolute path of the content.
 * @return The size in bytes, or `null` when there is no content at [path], or throw on error.
 */
internal expect suspend fun getPlatformContentSize(path: String): Long?

/**
 * Opens a file outside the application, whatever its type.
 *
 * @param path The absolute path of the file.
 * @return `true` if a handler was launched, `false` if the platform has none, or throw on error.
 */
internal expect suspend fun openPlatformFile(path: String): Boolean

/**
 * Saves a copy of a content outside the application, under the last segment of [path].
 *
 * @param path The absolute path of the content.
 * @param contentType The media type of the content.
 * @return The [ExportResult], or throw on error.
 */
internal expect suspend fun exportPlatformContent(path: String, contentType: String): ExportResult

/**
 * Deletes a file if it exists, whether it was saved as a text or as a content, or throws on error.
 *
 * @param path The absolute path of the file.
 */
internal expect suspend fun deletePlatformFile(path: String)

/**
 * Deletes a file of the application's cache directory if it exists.
 *
 * @param path The absolute path of the file.
 * @return `true` if there is no file at [path] anymore, `false` if it can't be deleted from here, or throw on error.
 */
internal expect suspend fun deletePlatformCacheFile(path: String): Boolean

/**
 * Deletes every file in the application's cache directory.
 *
 * @return `true` if the cache directory is empty, `false` if something in it could not be deleted, or throw on error.
 */
internal expect suspend fun clearPlatformCache(): Boolean
