package com.app.builder.ui.file

import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import io.ktor.utils.io.jvm.javaio.toByteReadChannel
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import com.app.builder.applicationContext
import com.app.builder.core.coroutine.Dispatcher
import com.app.builder.core.coroutine.runSuspendCatching
import com.app.builder.core.telemetry.Telemetry
import com.app.builder.data.storage.PickedFile
import com.app.builder.data.storage.writeContent

@Composable
actual fun rememberFilePicker(onPick: (PickedFile) -> Unit): () -> Unit {
    val currentOnPick by rememberUpdatedState(newValue = onPick)
    val scope = rememberCoroutineScope()
    val launcher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
        onResult = { uri ->
            if (uri != null) scope.launch { getPickedFile(uri = uri)?.let { currentOnPick(it) } }
        }
    )
    return {
        runCatching {
            launcher.launch(input = arrayOf("*/*"))
        }.onFailure {
            Telemetry.error(tag = TAG, message = "Unable to open the file picker", throwable = it)
        }
    }
}

/**
 * Reads the name, the size and the media type of a picked document.
 *
 * @param uri The URI of the document.
 * @return The picked file, or `null` when the document cannot be read.
 */
private suspend fun getPickedFile(uri: Uri): PickedFile? = withContext(context = Dispatcher.IO) {
    runSuspendCatching {
        val resolver = applicationContext.contentResolver
        val [name, size] = resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use { cursor ->
            if (!cursor.moveToFirst()) null else cursor.getString(0) to if (cursor.isNull(1)) null else cursor.getLong(1)
        } ?: (null to null)
        AndroidPickedFile(
            uri = uri,
            name = name ?: uri.lastPathSegment.orEmpty(),
            contentType = resolver.getType(uri) ?: PickedFile.UNKNOWN_CONTENT_TYPE,
            size = size
        )
    }.onFailure {
        Telemetry.error(tag = TAG, message = "Unable to read the picked file", throwable = it)
    }.getOrNull()
}

/**
 * A document picked through the Storage Access Framework.
 *
 * @property uri The URI of the document.
 */
private class AndroidPickedFile(private val uri: Uri, name: String, contentType: String, size: Long?): PickedFile(name = name, contentType = contentType, size = size) {
    override suspend fun copyTo(path: String): Boolean = withContext(context = Dispatcher.IO) {
        runSuspendCatching {
            val stream = applicationContext.contentResolver.openInputStream(uri) ?: error(message = "No document stream")
            stream.use { writeContent(path = path, content = it.toByteReadChannel()) }
        }.onFailure {
            Telemetry.error(tag = TAG, message = "Unable to copy the picked file", throwable = it)
        }.getOrDefault(defaultValue = false)
    }
}

private const val TAG = "FilePicker"
