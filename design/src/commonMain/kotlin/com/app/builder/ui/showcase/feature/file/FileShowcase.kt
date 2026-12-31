package com.app.builder.ui.showcase.feature.file

import kotlin.time.Instant
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.PreviewLightDark
import androidx.compose.ui.unit.dp
import com.app.builder.core.security.uuid
import com.app.builder.domain.file.FileMetadata
import com.app.builder.ui.Preview
import com.app.builder.ui.feature.file.FileCard
import com.app.builder.ui.feature.file.FileItem
import com.app.builder.ui.feature.file.FileList
import com.app.builder.ui.showcase.ShowcaseSection

/** Displays the file list, and the file card read-only and editable. */
@Composable
fun FileShowcase() {
    Column(
        modifier = Modifier.padding(all = 16.dp),
        verticalArrangement = Arrangement.spacedBy(space = 32.dp),
    ) {
        ShowcaseSection(title = "List") { FileListPreview() }
        ShowcaseSection(title = "Card") { FileCardPreview() }
        ShowcaseSection(title = "Editable card") { FileEditableCardPreview() }
    }
}

/** Seven sample files: one of each type with its own icon, one public, one not uploaded yet whose owner is unknown, and one deleted. */
@Composable
private fun rememberFileItems(): ImmutableList<FileItem> = remember {
    persistentListOf(
        FileItem(file = FileMetadata(userUuid = uuid(), modifiedAt = Instant.parse(input = "2026-11-09T10:00:00Z"), name = "Boiler.jpg", contentType = "image/jpeg"), size = "1.2 MB", userName = "Vitor Ribeiro"),
        FileItem(file = FileMetadata(userUuid = uuid(), modifiedAt = Instant.parse(input = "2026-11-10T14:30:00Z"), name = "Safety plan.pdf", contentType = "application/pdf", public = true), size = "640.0 KB", userName = "Jane Doe"),
        FileItem(file = FileMetadata(userUuid = uuid(), modifiedAt = Instant.parse(input = "2026-11-10T16:00:00Z"), name = "Lift.mp4", contentType = "video/mp4"), size = "24.8 MB", userName = "Jane Doe"),
        FileItem(file = FileMetadata(userUuid = uuid(), modifiedAt = Instant.parse(input = "2026-11-11T08:15:00Z"), name = "Compressor.m4a", contentType = "audio/mp4")),
        FileItem(file = FileMetadata(userUuid = uuid(), modifiedAt = Instant.parse(input = "2026-11-11T09:00:00Z"), name = "Readings.txt", contentType = "text/plain"), size = "2.0 KB", userName = "Vitor Ribeiro"),
        FileItem(file = FileMetadata(userUuid = uuid(), modifiedAt = Instant.parse(input = "2026-11-11T11:45:00Z"), name = "Floor plan.dwg", contentType = "application/octet-stream"), size = "3.4 MB", userName = "Vitor Ribeiro"),
        FileItem(file = FileMetadata(userUuid = uuid(), modifiedAt = Instant.parse(input = "2026-11-12T09:00:00Z"), deletedAt = Instant.parse(input = "2026-11-12T09:00:00Z"), name = "Old plan.pdf", contentType = "application/pdf"), size = "512.0 KB", userName = "Jane Doe"),
    )
}

/** The file list with every property shown, the second file selected and a click selecting the clicked file. */
@Composable
private fun FileListPreview() {
    val items = rememberFileItems()
    var selectedUuid by remember { mutableStateOf(value = items[1].file.uuid.toString()) }
    FileList(
        modifier = Modifier.height(height = 240.dp),
        items = items,
        selectedUuid = selectedUuid,
        onClick = { selectedUuid = it.file.uuid.toString() }
    )
}

/** The file card showing a file read-only, with its content buttons. */
@Composable
private fun FileCardPreview() {
    val items = rememberFileItems()
    FileCard(item = items[0], onOpenClick = {}, onDownloadClick = {})
}

/** The file card in edit mode, with typed text and the public switch changing the shown file. */
@Composable
private fun FileEditableCardPreview() {
    val items = rememberFileItems()
    var item by remember { mutableStateOf(value = items[1]) }
    FileCard(
        item = item,
        enabled = true,
        onNameChange = { item = item.copy(file = item.file.copy(name = it)) },
        onPublicChange = { item = item.copy(file = item.file.copy(public = it)) }
    )
}

/** Previews the file showcase in light and dark themes. */
@PreviewLightDark
@Composable
private fun FileShowcasePreview() = Preview {
    FileShowcase()
}
