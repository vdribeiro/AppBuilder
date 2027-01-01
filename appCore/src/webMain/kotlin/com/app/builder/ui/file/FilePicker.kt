package com.app.builder.ui.file

import kotlinx.coroutines.withContext
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import com.app.builder.core.coroutine.Dispatcher
import com.app.builder.core.coroutine.runSuspendCatching
import com.app.builder.core.telemetry.Telemetry
import com.app.builder.data.storage.PickedFile
import com.app.builder.data.storage.blobSize
import com.app.builder.data.storage.putBlob

@Composable
actual fun rememberFilePicker(onPick: (PickedFile) -> Unit): () -> Unit {
    val currentOnPick by rememberUpdatedState(newValue = onPick)
    return { pickFile { file, name, contentType -> currentOnPick(WebPickedFile(file = file, name = name, contentType = contentType.ifEmpty { PickedFile.UNKNOWN_CONTENT_TYPE })) } }
}

/**
 * A `File` picked in the browser.
 *
 * @property file The `File`, which is a `Blob`.
 */
private class WebPickedFile(private val file: JsAny, name: String, contentType: String): PickedFile(name = name, contentType = contentType, size = blobSize(blob = file)) {
    override suspend fun copyTo(path: String): Boolean = withContext(context = Dispatcher.IO) {
        runSuspendCatching {
            putBlob(path = path, blob = file)
            true
        }.onFailure {
            Telemetry.error(tag = TAG, message = "Unable to copy the picked file", throwable = it)
        }.getOrDefault(defaultValue = false)
    }
}

/**
 * Opens the file picker of the browser.
 *
 * @param onPick Invoked with the picked `File`, its name and its media type, which is empty when the browser does not know it.
 */
@JsFun(
    code = """(onPick) => {
        const input = document.createElement('input');
        input.type = 'file';
        input.onchange = () => {
            const file = input.files[0];
            if (file) onPick(file, file.name, file.type);
        };
        input.click();
    }"""
)
private external fun pickFile(onPick: (JsAny, String, String) -> Unit)

private const val TAG = "FilePicker"
