package com.app.builder.ui.feature.file

import androidx.compose.runtime.Immutable
import com.app.builder.domain.file.FileMetadata

/**
 * A file as shown by [FileList] and [FileCard].
 *
 * @property file The file.
 * @property size The formatted size of the content, or `null` while the content is not uploaded.
 * @property userName The name of the user that owns the file, or `null` when the user is unknown.
 */
@Immutable
data class FileItem(
    val file: FileMetadata,
    val size: String? = null,
    val userName: String? = null,
)
