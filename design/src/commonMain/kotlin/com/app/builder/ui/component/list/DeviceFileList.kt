package com.app.builder.ui.component.list

import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.InsertDriveFile
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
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
 * File list.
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
            EntityRow(
                modifier = Modifier
                    .testTag(tag = "file_item_$index")
                    .then(other = onClick?.let { Modifier.clickable { it(item) } } ?: Modifier),
                headline = item.name,
                headlineOverflow = TextOverflow.MiddleEllipsis,
                supporting = item.size,
                metadata = listOf(item.modifiedAt?.let { getDateTime(utc = it) }),
                leadingContent = { Icon(imageVector = Icons.AutoMirrored.Filled.InsertDriveFile) },
                trailingContent = onDelete?.let {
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

/**
 * File item.
 *
 * @property path The absolute path of the file, used as the item's identity.
 * @property name The file name shown as the headline.
 * @property size The already formatted size of the file. Defaults to `null`.
 * @property modifiedAt When the file was last modified, as a UTC ISO-8601 string shown as a localized date-time. Defaults to `null`.
 */
@Stable
data class DeviceFileItem(
    val path: String,
    val name: String,
    val size: String? = null,
    val modifiedAt: String? = null
)

@PreviewLightDark
@Composable
private fun DeviceFileListPreview() = Preview {
    DeviceFileList(
        items = persistentListOf(
            DeviceFileItem(
                path = "/cache/photo_1.jpg",
                name = "photo_1.jpg",
                size = "1.2 MB",
                modifiedAt = "2026-11-09T10:00:00Z"
            ),
            DeviceFileItem(
                path = "/cache/video_1.mp4",
                name = "video_1.mp4"
            )
        )
    )
}
