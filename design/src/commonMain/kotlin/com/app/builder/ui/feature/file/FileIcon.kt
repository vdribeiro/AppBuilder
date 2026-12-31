package com.app.builder.ui.feature.file

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.InsertDriveFile
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.PreviewLightDark
import androidx.compose.ui.unit.dp
import com.app.builder.ui.Preview
import com.app.builder.ui.core.image.Icon

/**
 * The icon of a file: one for images, videos, audio, PDFs and text, and a generic one for any other type.
 *
 * @param modifier The [Modifier] to be applied to the root layout.
 * @param contentType The media type of the file.
 */
@Composable
internal fun FileIcon(modifier: Modifier = Modifier, contentType: String = "") {
    Icon(
        modifier = modifier,
        imageVector = when {
            contentType.startsWith(prefix = "image/", ignoreCase = true) -> Icons.Default.Image
            contentType.startsWith(prefix = "video/", ignoreCase = true) -> Icons.Default.Movie
            contentType.startsWith(prefix = "audio/", ignoreCase = true) -> Icons.Default.MusicNote
            contentType.startsWith(prefix = "application/pdf", ignoreCase = true) -> Icons.Default.PictureAsPdf
            contentType.startsWith(prefix = "text/", ignoreCase = true) -> Icons.Default.Description
            else -> Icons.AutoMirrored.Filled.InsertDriveFile
        }
    )
}

@PreviewLightDark
@Composable
private fun FileIconPreview() = Preview {
    Row(horizontalArrangement = Arrangement.spacedBy(space = 8.dp)) {
        listOf(
            "image/jpeg",
            "video/mp4",
            "audio/mp4",
            "application/pdf",
            "text/plain",
            "application/zip"
        ).forEach { FileIcon(contentType = it) }
    }
}
