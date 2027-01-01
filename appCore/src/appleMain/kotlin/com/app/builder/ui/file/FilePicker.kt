package com.app.builder.ui.file

import kotlinx.coroutines.withContext
import platform.Foundation.NSURL
import platform.UIKit.UIApplication
import platform.UIKit.UIDocumentPickerDelegateProtocol
import platform.UIKit.UIDocumentPickerViewController
import platform.UniformTypeIdentifiers.UTType
import platform.UniformTypeIdentifiers.UTTypeItem
import platform.darwin.NSObject
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import com.app.builder.core.coroutine.Dispatcher
import com.app.builder.core.telemetry.Telemetry
import com.app.builder.data.storage.PickedFile
import com.app.builder.data.storage.copyContent

@Composable
actual fun rememberFilePicker(onPick: (PickedFile) -> Unit): () -> Unit {
    val currentOnPick by rememberUpdatedState(newValue = onPick)
    val delegate = remember { FilePickerDelegate { currentOnPick(it) } }
    return {
        runCatching {
            val controller = UIDocumentPickerViewController(forOpeningContentTypes = listOf(element = UTTypeItem), asCopy = true)
            controller.delegate = delegate
            val presenter = generateSequence(seed = UIApplication.sharedApplication.keyWindow?.rootViewController) { it.presentedViewController }.lastOrNull() ?: error(message = "No view controller")
            presenter.presentViewController(viewControllerToPresent = controller, animated = true, completion = null)
        }.onFailure {
            Telemetry.error(tag = TAG, message = "Unable to open the file picker", throwable = it)
        }
    }
}

/**
 * Receives the document the user picked.
 *
 * @property onPick Invoked with the picked file.
 */
private class FilePickerDelegate(private val onPick: (PickedFile) -> Unit): NSObject(), UIDocumentPickerDelegateProtocol {
    override fun documentPicker(controller: UIDocumentPickerViewController, didPickDocumentsAtURLs: List<*>) {
        (didPickDocumentsAtURLs.firstOrNull() as? NSURL)?.let { onPick(ApplePickedFile(url = it)) }
    }
}

/**
 * A document picked in the document picker, which already made a temporary copy of it.
 *
 * @property url The URL of the temporary copy.
 */
private class ApplePickedFile(private val url: NSURL): PickedFile(
    name = url.lastPathComponent.orEmpty(),
    contentType = url.pathExtension?.let { UTType.typeWithFilenameExtension(filenameExtension = it) }?.preferredMIMEType ?: UNKNOWN_CONTENT_TYPE,
    size = null
) {
    override suspend fun copyTo(path: String): Boolean = withContext(context = Dispatcher.IO) {
        url.path?.let { copyContent(source = it, destination = path) } == true
    }
}

private const val TAG = "FilePicker"
