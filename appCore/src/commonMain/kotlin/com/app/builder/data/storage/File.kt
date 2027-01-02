package com.app.builder.data.storage

import kotlinx.coroutines.withContext
import kotlinx.io.buffered
import kotlinx.io.files.Path
import kotlinx.io.files.SystemFileSystem
import kotlinx.io.readString
import kotlinx.io.writeString
import io.ktor.utils.io.ByteReadChannel
import io.ktor.utils.io.readAvailable
import io.ktor.utils.io.writeFully
import io.ktor.utils.io.writer
import com.app.builder.core.coroutine.Dispatcher
import com.app.builder.core.coroutine.runSuspendCatching
import com.app.builder.core.platform.appCachePath
import com.app.builder.core.security.uuid
import com.app.builder.core.telemetry.Telemetry

private const val TAG = "File"

/** The characters some file system does not allow in a name. */
private const val RESERVED_CHARACTERS = "/\\:*?\"<>|"

/** The most characters [toSafeFileName] keeps of the name of a file. */
private const val MAX_NAME_LENGTH = 80

/** The size, in bytes, of the chunks a content is read and written in. */
internal const val CHUNK_SIZE = 64 * 1024

/** The extensions of the files that can be opened by [isOpenable]. */
private val openableExtensions = setOf(
    "jpg", "jpeg", "png", "gif", "webp", "heic", "heif", "bmp", "tif", "tiff",
    "mp4", "m4v", "mov", "webm", "mkv", "avi", "3gp",
    "mp3", "m4a", "aac", "wav", "ogg", "flac",
    "pdf", "txt", "csv", "docx", "xlsx", "pptx", "odt", "ods", "odp"
)

/** The outcome of [exportContent]. */
enum class ExportResult {
    /** The copy is in the Downloads folder. */
    SAVED,
    /** The system or the browser took over, and tells the user how it goes. */
    HANDED_OVER,
    /** No copy was saved. */
    FAILED
}

/**
 * A file held in one of the application's own directories.
 *
 * @property path The absolute path of the file, or the storage key on platforms without a file system.
 * @property name The file name, including its extension.
 * @property size The size of the file in bytes.
 * @property modifiedAt The epoch milliseconds of the last modification, or null when the platform does not track it.
 */
data class DeviceFile(
    val path: String,
    val name: String,
    val size: Long,
    val modifiedAt: Long?
)

/**
 * A file the user picked on the device, which stays where it is until it is copied.
 *
 * @property name The name of the file, including its extension.
 * @property contentType The media type of the content.
 * @property size The size of the content in bytes, or `null` when it is unknown before the copy.
 */
abstract class PickedFile(
    val name: String,
    val contentType: String,
    val size: Long?
) {
    /**
     * Copies the content to the storage of the application.
     *
     * @param path The path of the copy, read with [readContent].
     * @return `true` if the whole content was copied, `false` otherwise.
     */
    abstract suspend fun copyTo(path: String): Boolean

    companion object {
        /** The media type of a content of unknown type. */
        const val UNKNOWN_CONTENT_TYPE = "application/octet-stream"
    }
}

/**
 * Turns the name of a file into one that is safe to save on every platform and stays inside its directory, keeping its extension.
 *
 * @receiver The name of the file.
 * @return The safe name.
 */
fun String.toSafeFileName(): String = map { if (it.isISOControl() || it in RESERVED_CHARACTERS) '_' else it }
    .joinToString(separator = "")
    .takeLast(n = MAX_NAME_LENGTH)
    .trim { it == '.' || it.isWhitespace() }
    .ifEmpty { "file" }

/**
 * Saves a small text under [path], replacing what it holds.
 * Holds the whole text in memory. Use [writeContent] for anything else.
 *
 * @param path The absolute path of the file.
 * @param content The text to save.
 * @return `true` if the text was saved, `false` if it failed.
 */
suspend fun saveText(path: String, content: String): Boolean = withContext(context = Dispatcher.IO) {
    runSuspendCatching {
        savePlatformText(path = path, content = content)
        true
    }.onFailure {
        Telemetry.error(tag = TAG, message = "Unable to save file $path", throwable = it)
    }.getOrDefault(defaultValue = false)
}

/**
 * Writes [content] to a temporary file and then moves it over [path], without forcing it to disk. Throws on error.
 * Android and Apple save their texts with it.
 *
 * @param path The absolute path of the file.
 * @param content The text to write.
 */
internal fun saveSystemText(path: String, content: String) {
    val temporary = Path("$path.${uuid()}.tmp")
    try {
        SystemFileSystem.sink(path = temporary).buffered().use { it.writeString(string = content) }
        SystemFileSystem.atomicMove(source = temporary, destination = Path(path))
    } finally {
        runCatching {
            deleteSystemFile(path = temporary.toString())
        }.onFailure {
            Telemetry.error(tag = TAG, message = "Unable to delete $temporary", throwable = it)
        }
    }
}

/**
 * Saves a content under [path], replacing what it holds, without holding it in memory. An interrupted write leaves [path] as it was.
 *
 * @param path The absolute path of the content.
 * @param content The content to save.
 * @return `true` if the whole content was saved, `false` if it failed.
 */
suspend fun writeContent(path: String, content: ByteReadChannel): Boolean = withContext(context = Dispatcher.IO) {
    runSuspendCatching {
        writePlatformContent(path = path, content = content)
        true
    }.onFailure {
        Telemetry.error(tag = TAG, message = "Unable to write content", throwable = it)
    }.getOrDefault(defaultValue = false)
}

/**
 * Creates the directories of [path], writes [content] to a temporary file in chunks and then moves it over [path]. Throws on error, also when [content] fails before its end.
 *
 * @param path The absolute path of the file.
 * @param content The content to write.
 */
internal suspend fun writeSystemContent(path: String, content: ByteReadChannel) {
    val destination = Path(path)
    val temporary = Path("$path.tmp")
    try {
        destination.parent?.let { SystemFileSystem.createDirectories(path = it) }
        SystemFileSystem.sink(path = temporary).buffered().use { sink ->
            val buffer = ByteArray(size = CHUNK_SIZE)
            var count = content.readAvailable(buffer = buffer)
            while (count >= 0) {
                sink.write(source = buffer, startIndex = 0, endIndex = count)
                count = content.readAvailable(buffer = buffer)
            }
            // A channel that failed reads as one that ended
            content.closedCause?.let { throw it }
        }
        SystemFileSystem.atomicMove(source = temporary, destination = destination)
    } finally {
        runCatching {
            deleteSystemFile(path = temporary.toString())
        }.onFailure {
            Telemetry.error(tag = TAG, message = "Unable to delete $temporary", throwable = it)
        }
    }
}

/**
 * Loads the small text saved under [path] by [saveText].
 * Holds the whole text in memory. Use [readContent] for anything else.
 *
 * @param path The absolute path of the file.
 * @return The text, or `null` if there is none, or it could not be read.
 */
suspend fun loadText(path: String): String? = withContext(context = Dispatcher.IO) {
    runSuspendCatching {
        loadPlatformText(path = path)
    }.onFailure {
        Telemetry.error(tag = TAG, message = "Unable to load file $path", throwable = it)
    }.getOrNull()
}

/**
 * Reads the whole file at [path] as a text. Throws on error.
 *
 * @param path The absolute path of the file.
 * @return The text, or `null` if there is no file at [path].
 */
internal fun loadSystemText(path: String): String? {
    val file = Path(path)
    if (SystemFileSystem.metadataOrNull(path = file)?.isRegularFile != true) return null
    return SystemFileSystem.source(path = file).buffered().use { it.readString() }
}

/**
 * Reads the content saved under [path] by [writeContent] in chunks, without holding it in memory.
 * A failure is thrown and not reported, so the caller knows the chunks it received are not the whole content.
 *
 * @param path The absolute path of the content.
 * @param onChunk Invoked with each chunk, in order.
 * @throws Throwable If there is no content at [path], or it cannot be read.
 */
suspend fun readContent(path: String, onChunk: suspend (ByteArray) -> Unit) = withContext(context = Dispatcher.IO) {
    readPlatformContent(path = path, onChunk = onChunk)
}

/**
 * Reads the file at [path] in chunks. Throws on error, also when there is no file at [path].
 *
 * @param path The absolute path of the file.
 * @param onChunk Invoked with each chunk, in order.
 */
internal suspend fun readSystemContent(path: String, onChunk: suspend (ByteArray) -> Unit) = SystemFileSystem.source(path = Path(path)).buffered().use { source ->
    val buffer = ByteArray(size = CHUNK_SIZE)
    var count = source.readAtMostTo(sink = buffer)
    while (count >= 0) {
        onChunk(buffer.copyOf(newSize = count))
        count = source.readAtMostTo(sink = buffer)
    }
}

/**
 * Lists every file held under [path], including the ones in its subdirectories.
 *
 * @param path The absolute path of the directory to list.
 * @return The files found, or an empty list if the directory does not exist or could not be read.
 */
suspend fun listFiles(path: String): List<DeviceFile> = withContext(context = Dispatcher.IO) {
    runSuspendCatching {
        listPlatformFiles(path = path)
    }.onFailure {
        Telemetry.error(tag = TAG, message = "Unable to list files in $path", throwable = it)
    }.getOrDefault(defaultValue = emptyList())
}

/**
 * Gets the size of the content saved under [path].
 *
 * @param path The absolute path of the content.
 * @return The size in bytes, or `null` if there is no content at [path] or it could not be read.
 */
suspend fun getContentSize(path: String): Long? = withContext(context = Dispatcher.IO) {
    runSuspendCatching {
        getPlatformContentSize(path = path)
    }.onFailure {
        Telemetry.error(tag = TAG, message = "Unable to get content size", throwable = it)
    }.getOrNull()
}

/**
 * Reads the size of the file at [path]. Throws on error.
 *
 * @param path The absolute path of the file.
 * @return The size in bytes, or `null` if there is no file at [path].
 */
internal fun getSystemContentSize(path: String): Long? = SystemFileSystem.metadataOrNull(path = Path(path))?.takeIf { it.isRegularFile }?.size

/**
 * Copies a content with [readContent] and [writeContent], replacing what [destination] holds, without holding it in memory.
 *
 * @param source The absolute path of the content to copy.
 * @param destination The absolute path of the copy.
 * @return `true` if the whole content was copied, `false` if there is no content at [source] or the copy failed.
 */
suspend fun copyContent(source: String, destination: String): Boolean = withContext(context = Dispatcher.IO) {
    if (getContentSize(path = source) == null) return@withContext false
    val reading = writer { readContent(path = source) { channel.writeFully(value = it) } }
    val copied = writeContent(path = destination, content = reading.channel)
    // Stops the reading when write failed before its end
    reading.channel.cancel(cause = null)
    copied
}

/**
 * Checks whether [openFile] opens a file, which depends on its extension.
 *
 * @param name The name or the path of the file.
 * @return `true` if the file is an image, a video, an audio or a document that is safe to open.
 */
fun isOpenable(name: String): Boolean = name.substringAfterLast(delimiter = '.', missingDelimiterValue = "").lowercase() in openableExtensions

/**
 * Hands [path] over to the platform's default handler for its type, so the file opens outside the application.
 * Only the files allowed by [isOpenable] are opened.
 *
 * @param path The absolute path of the file to open.
 * @return `true` if a handler was launched, `false` if the file is not openable, the platform has no handler for it or the hand off failed.
 */
suspend fun openFile(path: String): Boolean = withContext(context = Dispatcher.IO) {
    runSuspendCatching {
        if (!isOpenable(name = path)) error(message = "File type is not opened")
        openPlatformFile(path = path)
    }.onFailure {
        Telemetry.error(tag = TAG, message = "Unable to open file $path", throwable = it)
    }.getOrDefault(defaultValue = false)
}

/**
 * Saves a copy of a content outside the application, under the last segment of [path].
 *
 * @param path The absolute path of the content.
 * @param contentType The media type of the content.
 * @return The [ExportResult]. A failure is [ExportResult.FAILED] and is reported to [Telemetry].
 */
suspend fun exportContent(path: String, contentType: String): ExportResult = withContext(context = Dispatcher.IO) {
    runSuspendCatching {
        exportPlatformContent(path = path, contentType = contentType)
    }.onFailure {
        Telemetry.error(tag = TAG, message = "Unable to export content", throwable = it)
    }.getOrDefault(defaultValue = ExportResult.FAILED)
}

/**
 * Deletes what is saved under [path].
 *
 * @param path The absolute path of the file.
 * @return `true` if there is nothing under [path] anymore, `false` if it failed.
 */
suspend fun deleteFile(path: String): Boolean = withContext(context = Dispatcher.IO) {
    runSuspendCatching {
        deletePlatformFile(path = path)
        true
    }.onFailure {
        Telemetry.error(tag = TAG, message = "Unable to delete file $path", throwable = it)
    }.getOrDefault(defaultValue = false)
}

/**
 * Deletes the file at [path] if there is one. Throws on error.
 *
 * @param path The absolute path of the file.
 */
internal fun deleteSystemFile(path: String) = SystemFileSystem.delete(path = Path(path), mustExist = false)

/**
 * Deletes a file of the application's cache directory, and refuses any other path.
 *
 * @param path The absolute path of the file.
 * @return `true` if there is no file at [path] anymore, `false` if it is outside the cache directory, or it failed.
 */
suspend fun deleteCacheFile(path: String): Boolean = withContext(context = Dispatcher.IO) {
    runSuspendCatching {
        deletePlatformCacheFile(path = path)
    }.onFailure {
        Telemetry.error(tag = TAG, message = "Unable to delete cache file $path", throwable = it)
    }.getOrDefault(defaultValue = false)
}

/**
 * Deletes the file at [path] when its real path is inside the cache directory, so neither `..` nor a link reaches outside it. Throws on error.
 *
 * @param path The absolute path of the file.
 * @return `true` if there is no file at [path] anymore, `false` if it is a directory or is outside the cache directory.
 */
internal fun deleteSystemCacheFile(path: String): Boolean {
    val cache = SystemFileSystem.resolve(path = Path(appCachePath))
    val file = Path(path)
    val existing = generateSequence(seed = file) { it.parent }.first { SystemFileSystem.exists(path = it) }
    val resolved = SystemFileSystem.resolve(path = existing)
    val inCache = generateSequence(seed = resolved) { it.parent }.any { it == cache }
    return when {
        !inCache -> false
        existing != file -> true
        SystemFileSystem.metadataOrNull(path = resolved)?.isRegularFile != true -> false
        else -> {
            SystemFileSystem.delete(path = resolved)
            true
        }
    }
}

/**
 * Deletes every file in the application's cache directory.
 *
 * @return `true` if the cache directory is empty, `false` if something in it could not be deleted.
 */
suspend fun clearCache(): Boolean = withContext(context = Dispatcher.IO) {
    runSuspendCatching {
        clearPlatformCache()
    }.onFailure {
        Telemetry.error(tag = TAG, message = "Unable to clear cache", throwable = it)
    }.getOrDefault(defaultValue = false)
}

/**
 * Deletes everything in the cache directory, going on when one deletion fails.
 *
 * @return `true` if the cache directory is empty, `false` if something in it could not be deleted.
 */
internal fun clearSystemCache(): Boolean {
    val cache = Path(appCachePath)
    return !SystemFileSystem.exists(path = cache) || deleteChildren(directory = SystemFileSystem.resolve(path = cache))
}

/**
 * Deletes everything in a directory. A link is deleted without touching what it points to.
 *
 * @param directory The real path of the directory.
 * @return `true` if everything was deleted, `false` otherwise.
 */
private fun deleteChildren(directory: Path): Boolean = SystemFileSystem.list(directory = directory).map { child ->
    runCatching {
        val isDirectory = SystemFileSystem.metadataOrNull(path = child)?.isDirectory == true && SystemFileSystem.resolve(path = child) == child
        val emptied = !isDirectory || deleteChildren(directory = child)
        if (emptied) SystemFileSystem.delete(path = child, mustExist = false)
        emptied
    }.onFailure {
        Telemetry.error(tag = TAG, message = "Unable to delete $child", throwable = it)
    }.getOrDefault(defaultValue = false)
}.all { it }
