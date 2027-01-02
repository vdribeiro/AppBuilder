package com.app.builder.data.storage

import java.io.File
import io.ktor.utils.io.ByteReadChannel
import android.content.ContentValues
import android.content.Intent
import android.os.Build
import android.provider.MediaStore
import android.webkit.MimeTypeMap
import androidx.core.content.FileProvider
import com.app.builder.applicationContext

internal actual suspend fun savePlatformText(path: String, content: String) = saveSystemText(path = path, content = content)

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
    val uri = FileProvider.getUriForFile(applicationContext, "${applicationContext.packageName}.fileprovider", file)
    val mimeType = MimeTypeMap.getSingleton().getMimeTypeFromExtension(file.extension.lowercase()) ?: "*/*"
    val intent = Intent(Intent.ACTION_VIEW).apply {
        setDataAndType(uri, mimeType)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    applicationContext.startActivity(intent)
    return true
}

internal actual suspend fun exportPlatformContent(path: String, contentType: String): ExportResult {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) error(message = "Saving to Downloads needs Android 10")
    val resolver = applicationContext.contentResolver
    val values = ContentValues().apply {
        put(MediaStore.MediaColumns.DISPLAY_NAME, File(path).name)
        put(MediaStore.MediaColumns.MIME_TYPE, contentType)
        put(MediaStore.MediaColumns.IS_PENDING, 1)
    }
    val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values) ?: error(message = "No download entry")
    var saved = false
    try {
        val stream = resolver.openOutputStream(uri) ?: error(message = "No download stream")
        stream.use { readContent(path = path) { chunk -> it.write(chunk) } }
        resolver.update(uri, ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }, null, null)
        saved = true
    } finally {
        if (!saved) resolver.delete(uri, null, null)
    }
    return ExportResult.SAVED
}

internal actual suspend fun deletePlatformFile(path: String) = deleteSystemFile(path = path)

internal actual suspend fun deletePlatformCacheFile(path: String): Boolean = deleteSystemCacheFile(path = path)

internal actual suspend fun clearPlatformCache(): Boolean = clearSystemCache()
