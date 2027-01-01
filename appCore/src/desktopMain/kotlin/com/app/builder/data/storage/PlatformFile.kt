package com.app.builder.data.storage

import java.awt.Desktop
import java.io.File
import java.io.OutputStream
import java.nio.channels.FileChannel
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.nio.file.StandardOpenOption
import kotlinx.coroutines.withContext
import io.ktor.utils.io.ByteReadChannel
import com.app.builder.core.coroutine.Dispatcher
import com.app.builder.core.platform.OS
import com.app.builder.core.platform.getProperty
import com.app.builder.core.platform.platform
import com.app.builder.core.platform.runCommand

internal actual suspend fun savePlatformText(path: String, content: String) {
    File(path).writeAtomically { stream -> stream.write(content.encodeToByteArray()) }
}

internal actual suspend fun writePlatformContent(path: String, content: ByteReadChannel) = writeSystemContent(path = path, content = content)

internal actual suspend fun loadPlatformText(path: String): String? = loadSystemText(path = path)

internal actual suspend fun readPlatformContent(path: String, onChunk: suspend (ByteArray) -> Unit) = readSystemContent(path = path, onChunk = onChunk)

internal actual suspend fun listPlatformFiles(path: String): List<DeviceFile> = File(path)
    .walkTopDown()
    .filter { it.isFile }
    .map { DeviceFile(path = it.absolutePath, name = it.name, size = it.length(), modifiedAt = it.lastModified()) }
    .toList()

internal actual suspend fun getPlatformContentSize(path: String): Long? = getSystemContentSize(path = path)

internal actual suspend fun openPlatformFile(path: String): Boolean {
    val file = File(path)
    if (!file.exists()) error(message = "File does not exist")
    if (!Desktop.isDesktopSupported() || !Desktop.getDesktop().isSupported(Desktop.Action.OPEN)) error(message = "No desktop handler available")
    @Suppress("BlockingMethodInNonBlockingContext")
    Desktop.getDesktop().open(file)
    return true
}

internal actual suspend fun exportPlatformContent(path: String, contentType: String): ExportResult {
    val destination = getFreeFile(directory = getDownloadsDirectory(), name = File(path).name)
    return if (copyContent(source = path, destination = destination.absolutePath)) ExportResult.SAVED else ExportResult.FAILED
}

internal actual suspend fun deletePlatformFile(path: String) = deleteSystemFile(path = path)

internal actual suspend fun deletePlatformCacheFile(path: String): Boolean = deleteSystemCacheFile(path = path)

internal actual suspend fun clearPlatformCache(): Boolean = clearSystemCache()

/**
 * Replaces this file with the bytes written by [write], so the file holds either its previous or its new content, never a partial one.
 * The content goes to a temporary file in the same directory, is flushed to disk, and is then moved over this file in one step.
 *
 * @param write Writes the new content to the given stream.
 */
internal suspend fun File.writeAtomically(write: (OutputStream) -> Unit) = withContext(context = Dispatcher.IO) {
    val temporary = File.createTempFile(".$name.", ".tmp", parentFile)
    try {
        temporary.outputStream().use { stream ->
            write(stream)
            stream.fd.sync()
        }
        Files.move(temporary.toPath(), toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
    } finally {
        temporary.delete()
    }
}

/**
 * Runs [block] while holding an exclusive lock on [file], shared with every other process of the app.
 *
 * @param file The lock file, created if missing.
 * @param block The work to run under the lock.
 * @return The result of [block].
 */
internal suspend inline fun <T> withFileLock(file: File, crossinline block: suspend () -> T): T = withContext(context = Dispatcher.IO) {
    FileChannel.open(file.toPath(), StandardOpenOption.CREATE, StandardOpenOption.WRITE).use { channel ->
        channel.lock().use { block() }
    }
}

/**
 * Gets the Downloads folder of the user, which on Linux is the one set in the desktop environment.
 *
 * @return The Downloads folder.
 */
private fun getDownloadsDirectory(): File {
    val directory = if (platform.os == OS.Linux) runCommand(command = listOf("xdg-user-dir", "DOWNLOAD"))?.trim() else null
    return directory?.takeIf { it.isNotEmpty() }?.let { File(it) } ?: File(getProperty("user.home"), "Downloads")
}

/**
 * Gets a file of [directory] that does not exist yet, numbering [name] when it is taken.
 *
 * @param directory The directory of the file.
 * @param name The wanted name.
 * @return The file, such as `Plan.pdf` or `Plan (1).pdf`.
 */
private fun getFreeFile(directory: File, name: String): File {
    val wanted = File(directory, name)
    val extension = wanted.extension.let { if (it.isEmpty()) "" else ".$it" }
    return generateSequence(seed = 0) { it + 1 }
        .map { if (it == 0) wanted else File(directory, "${wanted.nameWithoutExtension} ($it)$extension") }
        .first { !it.exists() }
}
