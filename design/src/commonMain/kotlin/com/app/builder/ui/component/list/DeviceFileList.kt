package com.app.builder.ui.component.list

import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.InsertDriveFile
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.PreviewLightDark
import com.app.builder.ui.Preview
import com.app.builder.ui.core.button.Button
import com.app.builder.ui.core.button.ButtonStyle
import com.app.builder.ui.core.image.Icon
import com.app.builder.ui.core.list.LazyColumn
import com.app.builder.ui.getDateTime

/**
 * File list. Each item shows the icon of its kind. A [DeviceFileKind.SYSTEM] item cannot be selected and has no delete button.
 *
 * @param modifier The [Modifier] to be applied to the root layout.
 * @param items An [ImmutableList] of [DeviceFileItem]s.
 * @param onClick A callback invoked when an item is selected by the user, or `null` for a list whose items cannot be selected.
 * @param onDelete A callback invoked when the delete button of an item is clicked, or `null` for a list without delete buttons.
 */
@Composable
fun DeviceFileList(
    modifier: Modifier = Modifier,
    items: ImmutableList<DeviceFileItem> = persistentListOf(),
    onClick: ((DeviceFileItem) -> Unit)? = null,
    onDelete: ((DeviceFileItem) -> Unit)? = null,
) {
    LazyColumn(
        modifier = modifier
            .testTag(tag = "file_list")
            .fillMaxSize(),
        horizontalAlignment = Alignment.Start
    ) {
        itemsIndexed(items = items, key = { _, item -> item.path }) { index, item ->
            val locked = item.kind == DeviceFileKind.SYSTEM
            EntityRow(
                modifier = Modifier
                    .testTag(tag = "file_item_$index")
                    .then(other = onClick?.takeUnless { locked }?.let { Modifier.clickable { it(item) } } ?: Modifier),
                headline = item.name,
                headlineOverflow = TextOverflow.MiddleEllipsis,
                supporting = item.size,
                metadata = listOf(item.modifiedAt?.let { getDateTime(utc = it) }),
                leadingContent = { Icon(imageVector = item.kind.icon, contentDescription = item.kind.name.lowercase()) },
                trailingContent = onDelete?.takeUnless { locked }?.let {
                    {
                        Button(
                            modifier = Modifier.testTag(tag = "file_delete_$index"),
                            style = ButtonStyle.TEXT,
                            content = { Icon(imageVector = Icons.Outlined.Delete, contentDescription = "delete") }
                        ) {
                            onDelete(item)
                        }
                    }
                }
            )
        }
    }
}

/** The icon of the kind of file. */
private val DeviceFileKind.icon: ImageVector
    get() = when (this) {
        DeviceFileKind.FILE -> Icons.AutoMirrored.Filled.InsertDriveFile
        DeviceFileKind.CACHE -> Icons.Filled.Download
        DeviceFileKind.SYSTEM -> Icons.Filled.Settings
    }

@PreviewLightDark
@Composable
private fun DeviceFileListPreview() = Preview {
    DeviceFileList(
        items = persistentListOf(
            DeviceFileItem(
                path = "/data/uploads/1",
                name = "1",
                kind = DeviceFileKind.FILE,
                size = "1.2 MB",
                modifiedAt = "2026-11-09T10:00:00Z"
            ),
            DeviceFileItem(
                path = "/cache/video_1.mp4",
                name = "video_1.mp4",
                kind = DeviceFileKind.CACHE
            ),
            DeviceFileItem(
                path = "/data/app.db",
                name = "app.db",
                kind = DeviceFileKind.SYSTEM
            )
        ),
        onClick = {},
        onDelete = {}
    )
}
