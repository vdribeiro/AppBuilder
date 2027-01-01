package com.app.builder.data.storage

import kotlinx.coroutines.withContext
import platform.Foundation.NSDate
import platform.Foundation.NSFileManager
import platform.Foundation.NSFileModificationDate
import platform.Foundation.NSFileSize
import platform.Foundation.NSFileType
import platform.Foundation.NSFileTypeRegular
import platform.Foundation.NSNumber
import platform.Foundation.NSString
import platform.Foundation.NSURL
import platform.Foundation.create
import platform.Foundation.lastPathComponent
import platform.Foundation.stringByAppendingPathComponent
import platform.Foundation.timeIntervalSince1970
import platform.UIKit.UIApplication
import platform.UIKit.UIDocumentInteractionController
import platform.UIKit.UIDocumentInteractionControllerDelegateProtocol
import platform.UIKit.UIDocumentPickerViewController
import platform.UIKit.UIViewController
import platform.darwin.NSObject
import io.ktor.utils.io.ByteReadChannel
import com.app.builder.core.coroutine.Dispatcher

internal actual suspend fun savePlatformText(path: String, content: String) = saveSystemText(path = path, content = content)

internal actual suspend fun writePlatformContent(path: String, content: ByteReadChannel) = writeSystemContent(path = path, content = content)

internal actual suspend fun loadPlatformText(path: String): String? = loadSystemText(path = path)

internal actual suspend fun readPlatformContent(path: String, onChunk: suspend (ByteArray) -> Unit) = readSystemContent(path = path, onChunk = onChunk)

internal actual suspend fun listPlatformFiles(path: String): List<DeviceFile> {
    val fileManager = NSFileManager.defaultManager
    return fileManager.subpathsAtPath(path = path)
        .orEmpty()
        .filterIsInstance<String>()
        .mapNotNull { subpath ->
            val fullPath = NSString.create(string = path).stringByAppendingPathComponent(str = subpath)
            val attributes = fileManager.attributesOfItemAtPath(path = fullPath, error = null) ?: return@mapNotNull null
            if (attributes[NSFileType] != NSFileTypeRegular) return@mapNotNull null
            DeviceFile(
                path = fullPath,
                name = NSString.create(string = fullPath).lastPathComponent,
                size = (attributes[NSFileSize] as? NSNumber)?.longLongValue ?: 0L,
                modifiedAt = (attributes[NSFileModificationDate] as? NSDate)?.let { (it.timeIntervalSince1970 * 1000).toLong() }
            )
        }
}

internal actual suspend fun getPlatformContentSize(path: String): Long? = getSystemContentSize(path = path)

internal actual suspend fun openPlatformFile(path: String): Boolean {
    if (!NSFileManager.defaultManager.fileExistsAtPath(path = path)) error(message = "File does not exist")
    return withContext(context = Dispatcher.Main) {
        val viewController = UIApplication.sharedApplication.keyWindow?.rootViewController ?: error(message = "No root view controller")
        val controller = UIDocumentInteractionController.interactionControllerWithURL(url = NSURL.fileURLWithPath(path = path))
        controller.delegate = documentDelegate
        documentController = controller
        controller.presentPreviewAnimated(animated = true) || controller.presentOptionsMenuFromRect(
            rect = viewController.view.bounds,
            inView = viewController.view,
            animated = true
        )
    }
}

internal actual suspend fun exportPlatformContent(path: String, contentType: String): ExportResult = withContext(context = Dispatcher.Main) {
    val controller = UIDocumentPickerViewController(forExportingURLs = listOf(element = NSURL.fileURLWithPath(path = path)), asCopy = true)
    val presenter = generateSequence(seed = UIApplication.sharedApplication.keyWindow?.rootViewController) { it.presentedViewController }.lastOrNull() ?: error(message = "No view controller")
    presenter.presentViewController(viewControllerToPresent = controller, animated = true, completion = null)
    ExportResult.HANDED_OVER
}

internal actual suspend fun deletePlatformFile(path: String) = deleteSystemFile(path = path)

internal actual suspend fun deletePlatformCacheFile(path: String): Boolean = deleteSystemCacheFile(path = path)

internal actual suspend fun clearPlatformCache(): Boolean = clearSystemCache()

/** Delegate handing UIKit the view controller the preview is presented from. */
private val documentDelegate: UIDocumentInteractionControllerDelegateProtocol = DocumentDelegate()

/** Holds the controller presenting the current preview, which UIKit does not retain on its own. */
private var documentController: UIDocumentInteractionController? = null

/** Resolves the view controller a [UIDocumentInteractionController] preview is presented from. */
private class DocumentDelegate: NSObject(), UIDocumentInteractionControllerDelegateProtocol {
    override fun documentInteractionControllerViewControllerForPreview(controller: UIDocumentInteractionController): UIViewController =
        UIApplication.sharedApplication.keyWindow?.rootViewController ?: UIViewController()

    override fun documentInteractionControllerDidEndPreview(controller: UIDocumentInteractionController) {
        documentController = null
    }
}
