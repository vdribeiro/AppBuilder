package com.app.builder.ui.feature.file

import kotlin.time.Instant
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.ImmutableSet
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.persistentSetOf
import kotlinx.collections.immutable.toImmutableSet
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.PreviewLightDark
import com.app.builder.core.security.uuid
import com.app.builder.domain.file.FileMetadata
import com.app.builder.domain.file.FileMetadata.Property
import com.app.builder.ui.InjectTranslations
import com.app.builder.ui.Preview
import com.app.builder.ui.component.list.EntityRow
import com.app.builder.ui.component.list.ScrollToItem
import com.app.builder.ui.core.list.LazyColumn
import com.app.builder.ui.getDateTime
import com.app.builder.ui.getTranslation

/**
 * File list, showing on each row only the properties in [visibleProperties]. The content type is shown as an icon.
 *
 * @param modifier The [Modifier] to be applied to the root layout.
 * @param items An [ImmutableList] of [FileItem]s.
 * @param visibleProperties The file properties shown on each row.
 * @param selectedUuid UUID of the file that is currently open, shown as selected, or `null` for none.
 * @param scrollToUuid UUID of the item the list scrolls to when it is not fully visible, or `null` for none.
 * @param onClick A callback invoked when an item is selected by the user.
 */
@Composable
fun FileList(
    modifier: Modifier = Modifier,
    items: ImmutableList<FileItem> = persistentListOf(),
    visibleProperties: ImmutableSet<Property> = Property.entries.toImmutableSet(),
    selectedUuid: String? = null,
    scrollToUuid: String? = null,
    onClick: (FileItem) -> Unit = {}
) {
    val state = rememberLazyListState()
    ScrollToItem(state = state, items = items, key = scrollToUuid) { it.file.uuid.toString() }

    LazyColumn(
        modifier = modifier
            .testTag(tag = "file_list")
            .fillMaxSize(),
        state = state,
        horizontalAlignment = Alignment.Start,
    ) {
        itemsIndexed(items = items, key = { _, item -> item.file.uuid.toString() }) { index, item ->
            val file = item.file
            val uuid = file.uuid.toString()
            EntityRow(
                modifier = Modifier
                    .testTag(tag = "file_row_$index")
                    .clickable { onClick(item) },
                selected = uuid == selectedUuid,
                deleted = file.deletedAt != null,
                headline = file.name.takeIf { Property.NAME in visibleProperties },
                headlineOverflow = TextOverflow.MiddleEllipsis,
                supporting = if (Property.SIZE in visibleProperties) item.size ?: getTranslation(key = "file_not_uploaded") else null,
                metadata = listOf(
                    item.userName?.takeIf { Property.USER_NAME in visibleProperties },
                    if (file.public && Property.PUBLIC in visibleProperties) getTranslation(key = "file_public") else null,
                    uuid.takeIf { Property.UUID in visibleProperties },
                    file.userUuid.takeIf { Property.USER_UUID in visibleProperties }?.toString(),
                    file.createdAt.takeIf { Property.CREATED_AT in visibleProperties }?.let { getDateTime(utc = it.toString()) },
                    file.modifiedAt.takeIf { Property.MODIFIED_AT in visibleProperties }?.let { getDateTime(utc = it.toString()) },
                    file.deletedAt?.takeIf { Property.DELETED_AT in visibleProperties }?.let { getDateTime(utc = it.toString()) },
                ),
                leadingContent = if (Property.CONTENT_TYPE in visibleProperties) {
                    { FileIcon(contentType = file.contentType) }
                } else null
            )
        }
    }
}

@PreviewLightDark
@Composable
private fun FileListPreview() = Preview {
    InjectTranslations(translations = mapOf("file_not_uploaded" to "Not uploaded yet", "file_public" to "Public"))
    val selected = FileMetadata(userUuid = uuid(), name = "Safety plan.pdf", contentType = "application/pdf", public = true)
    FileList(
        items = persistentListOf(
            FileItem(file = FileMetadata(userUuid = uuid(), name = "Boiler.jpg", contentType = "image/jpeg")),
            FileItem(file = selected, size = "1.2 MB", userName = "Vitor Ribeiro"),
            FileItem(file = FileMetadata(userUuid = uuid(), name = "Notes.txt", contentType = "text/plain", deletedAt = Instant.parse(input = "2026-11-09T10:00:00Z")), size = "2.0 KB")
        ),
        visibleProperties = persistentSetOf(Property.NAME, Property.CONTENT_TYPE, Property.SIZE, Property.PUBLIC, Property.USER_NAME),
        selectedUuid = selected.uuid.toString()
    )
}
