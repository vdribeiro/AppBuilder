package com.app.builder.data.storage

import kotlin.js.Promise
import kotlinx.browser.localStorage
import kotlinx.coroutines.await
import io.ktor.utils.io.ByteReadChannel
import io.ktor.utils.io.readAvailable
import com.app.builder.core.platform.appCachePath
import com.app.builder.core.security.toByteArray

internal actual suspend fun savePlatformText(path: String, content: String) {
    localStorage.setItem(key = path, value = content)
}

internal actual suspend fun writePlatformContent(path: String, content: ByteReadChannel) {
    val parts = createParts()
    val buffer = ByteArray(size = CHUNK_SIZE)
    var count = content.readAvailable(buffer = buffer)
    while (count >= 0) {
        val bytes = createBytes(size = count)
        for (index in 0 until count) setByte(bytes = bytes, index = index, value = buffer[index].toInt())
        addPart(parts = parts, bytes = bytes)
        count = content.readAvailable(buffer = buffer)
    }
    // A channel that failed reads as one that ended
    content.closedCause?.let { throw it }
    putBlob(path = path, blob = createBlob(parts = parts))
}

internal actual suspend fun loadPlatformText(path: String): String? = localStorage.getItem(key = path)

internal actual suspend fun readPlatformContent(path: String, onChunk: suspend (ByteArray) -> Unit) {
    val blob = getBlob(path = path) ?: error(message = "Content does not exist")
    val size = blobSize(blob = blob)
    var start = 0L
    while (start < size) {
        val end = (start + CHUNK_SIZE).coerceAtMost(maximumValue = size)
        onChunk(sliceBlob(blob = blob, start = start.toDouble(), end = end.toDouble()).await().toByteArray())
        start = end
    }
}

internal actual suspend fun listPlatformFiles(path: String): List<DeviceFile> {
    val prefix = "$path/"
    return (0 until localStorage.length)
        .mapNotNull { localStorage.key(index = it) }
        .filter { it.startsWith(prefix = prefix) }
        .map { key ->
            DeviceFile(
                path = key,
                name = key.removePrefix(prefix = prefix),
                size = localStorage.getItem(key = key)?.length?.toLong() ?: 0L,
                modifiedAt = null
            )
        }
}

internal actual suspend fun getPlatformContentSize(path: String): Long? = getBlob(path = path)?.let { blobSize(blob = it) }

// The browser has no file system.
internal actual suspend fun openPlatformFile(path: String): Boolean = false

internal actual suspend fun exportPlatformContent(path: String, contentType: String): ExportResult {
    val blob = getBlob(path = path) ?: error(message = "Content does not exist")
    downloadBlob(blob = blob, name = path.substringAfterLast(delimiter = '/'), contentType = contentType)
    return ExportResult.HANDED_OVER
}

internal actual suspend fun deletePlatformFile(path: String) {
    localStorage.removeItem(key = path)
    contentStore(operation = "delete", path = path, blob = null).await()
}

internal actual suspend fun deletePlatformCacheFile(path: String): Boolean {
    if (!path.startsWith(prefix = "$appCachePath/")) return false
    localStorage.removeItem(key = path)
    return true
}

internal actual suspend fun clearPlatformCache(): Boolean {
    (0 until localStorage.length)
        .mapNotNull { localStorage.key(index = it) }
        .filter { it.startsWith(prefix = "$appCachePath/") }
        .forEach { localStorage.removeItem(key = it) }
    deleteContents(prefix = "$appCachePath/")
    return true
}

/**
 * Deletes every content whose path starts with [prefix].
 *
 * @param prefix The start of the paths.
 */
internal suspend fun deleteContents(prefix: String) {
    contentStore(operation = "clear", path = prefix, blob = null).await()
}

/**
 * Gets the `Blob` saved under [path].
 *
 * @param path The storage key of the content.
 * @return The `Blob`, or `null` when there is none.
 */
internal suspend fun getBlob(path: String): JsAny? = contentStore(operation = "get", path = path, blob = null).await()

/**
 * Saves a `Blob` under [path], replacing the one it holds.
 *
 * @param path The storage key of the content.
 * @param blob The `Blob` to save.
 */
internal suspend fun putBlob(path: String, blob: JsAny) {
    contentStore(operation = "put", path = path, blob = blob).await()
}

/**
 * Reads the size of a `Blob`.
 *
 * @param blob The `Blob` to measure.
 * @return The size in bytes.
 */
internal fun blobSize(blob: JsAny): Long = readBlobSize(blob = blob).toLong()

/**
 * Runs one operation on the contents, which are held in IndexedDB as `Blob`s by their path.
 *
 * @param operation `get`, `put`, `delete`, or `clear` to delete every path starting with [path].
 * @param path The storage key of the content.
 * @param blob The `Blob` to put.
 * @return A [Promise] resolving to the `Blob` of a `get`, or to `null` when there is none.
 */
@JsFun(
    code = """
        (operation, path, blob) => new Promise((resolve, reject) => {
            const request = indexedDB.open("AppContent", 1);
            request.onupgradeneeded = () => request.result.createObjectStore("contents");
            request.onerror = () => reject(request.error);
            request.onsuccess = () => {
                const db = request.result;
                const tx = db.transaction("contents", operation === "get" ? "readonly" : "readwrite");
                const store = tx.objectStore("contents");
                let result = null;
                if (operation === "get") result = store.get(path);
                else if (operation === "put") store.put(blob, path);
                else if (operation === "delete") store.delete(path);
                else store.delete(IDBKeyRange.bound(path, path + String.fromCharCode(0xffff)));
                tx.oncomplete = () => { db.close(); resolve(result?.result ?? null); };
                tx.onabort = () => { db.close(); reject(tx.error); };
            };
        })
        """
)
private external fun contentStore(operation: String, path: String, blob: JsAny?): Promise<JsAny?>

/**
 * Reads the `size` property of a `Blob`.
 *
 * @param blob The `Blob` to measure.
 * @return The size in bytes.
 */
@JsFun(code = "(blob) => blob.size")
private external fun readBlobSize(blob: JsAny): Double

/**
 * Reads part of a `Blob`.
 *
 * @param blob The `Blob` to read.
 * @param start The position of the first byte.
 * @param end The position after the last byte.
 * @return A [Promise] resolving to a `Uint8Array` with the bytes.
 */
@JsFun(code = "async (blob, start, end) => new Uint8Array(await blob.slice(start, end).arrayBuffer())")
private external fun sliceBlob(blob: JsAny, start: Double, end: Double): Promise<JsAny>

/**
 * Creates the array holding the parts of a `Blob`.
 *
 * @return The empty array.
 */
@JsFun(code = "() => []")
private external fun createParts(): JsAny

/**
 * Creates a `Uint8Array`.
 *
 * @param size The number of bytes.
 * @return The `Uint8Array`, holding zeros.
 */
@JsFun(code = "(size) => new Uint8Array(size)")
private external fun createBytes(size: Int): JsAny

/** Sets the byte at [index] of a `Uint8Array`. */
@JsFun(code = "(bytes, index, value) => { bytes[index] = value; }")
private external fun setByte(bytes: JsAny, index: Int, value: Int)

/** Adds a `Uint8Array` to the parts of a `Blob`. */
@JsFun(code = "(parts, bytes) => { parts.push(bytes); }")
private external fun addPart(parts: JsAny, bytes: JsAny)

/**
 * Creates a `Blob` from its parts.
 *
 * @param parts The array holding the parts.
 * @return The `Blob`.
 */
@JsFun(code = "(parts) => new Blob(parts)")
private external fun createBlob(parts: JsAny): JsAny

/** Downloads a `Blob` through the browser, as a file called [name]. */
@JsFun(
    code = """(blob, name, contentType) => {
        const url = URL.createObjectURL(new Blob([blob], { type: contentType }));
        const link = document.createElement('a');
        link.href = url;
        link.download = name;
        document.body.appendChild(link);
        link.click();
        link.remove();
        setTimeout(() => URL.revokeObjectURL(url), 60000);
    }"""
)
private external fun downloadBlob(blob: JsAny, name: String, contentType: String)
