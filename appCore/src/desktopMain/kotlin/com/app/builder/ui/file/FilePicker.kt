package com.app.builder.ui.file

import java.awt.FileDialog
import java.awt.Frame
import java.io.File
import java.nio.file.Files
import kotlinx.coroutines.withContext
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import com.app.builder.core.coroutine.Dispatcher
import com.app.builder.core.telemetry.Telemetry
import com.app.builder.data.storage.PickedFile
import com.app.builder.data.storage.copyContent

@Composable
actual fun rememberFilePicker(onPick: (PickedFile) -> Unit): () -> Unit {
    val currentOnPick by rememberUpdatedState(newValue = onPick)
    return { pickFile()?.let { currentOnPick(it) } }
}

/**
 * Shows the file dialog of the system and waits for it to close.
 *
 * @return The picked file, or `null` when the user picked none or the dialog failed.
 */
private fun pickFile(): PickedFile? = runCatching {
    val dialog = FileDialog(null as Frame?)
    dialog.isVisible = true
    dialog.files.firstOrNull()?.let { DesktopPickedFile(file = it) }
}.onFailure {
    Telemetry.error(tag = TAG, message = "Unable to pick a file", throwable = it)
}.getOrNull()

/**
 * A file picked in the file dialog.
 *
 * @property file The file on disk.
 */
private class DesktopPickedFile(private val file: File): PickedFile(
    name = file.name,
    contentType = runCatching { Files.probeContentType(file.toPath()) }.getOrNull() ?: UNKNOWN_CONTENT_TYPE,
    size = file.length()
) {
    override suspend fun copyTo(path: String): Boolean = withContext(context = Dispatcher.IO) {
        copyContent(source = file.absolutePath, destination = path)
    }
}

private const val TAG = "FilePicker"
