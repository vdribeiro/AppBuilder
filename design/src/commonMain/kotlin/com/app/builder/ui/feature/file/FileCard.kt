package com.app.builder.ui.feature.file

import kotlin.time.Instant
import kotlinx.collections.immutable.persistentListOf
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.tooling.preview.PreviewLightDark
import androidx.compose.ui.unit.dp
import com.app.builder.core.security.uuid
import com.app.builder.domain.file.FileMetadata
import com.app.builder.ui.InjectTranslations
import com.app.builder.ui.Preview
import com.app.builder.ui.component.field.BooleanField
import com.app.builder.ui.component.field.FieldValue
import com.app.builder.ui.component.field.MetadataSection
import com.app.builder.ui.component.field.TextField
import com.app.builder.ui.core.button.Button
import com.app.builder.ui.core.card.Card
import com.app.builder.ui.getDateTime
import com.app.builder.ui.getTranslation

/**
 * A file card, showing every property of the file but its checksum, or none while [item] is `null`.
 *
 * @param modifier The [Modifier] to be applied to the root layout.
 * @param item The file to show, or `null` while it's still loading.
 * @param enabled Whether the file's name and whether it is public can be edited.
 * @param opening Whether the content is being opened, which disables both content buttons.
 * @param downloading Whether the content is being downloaded, which disables both content buttons.
 * @param onNameChange Callback for when the name changes.
 * @param onPublicChange Callback for when the public switch changes.
 * @param onOpenClick Callback for when the open button is clicked, or `null` to hide it.
 * @param onDownloadClick Callback for when the download button is clicked, or `null` to hide it.
 */
@Composable
fun FileCard(
    modifier: Modifier = Modifier,
    item: FileItem? = null,
    enabled: Boolean = false,
    opening: Boolean = false,
    downloading: Boolean = false,
    onNameChange: (String) -> Unit = {},
    onPublicChange: (Boolean) -> Unit = {},
    onOpenClick: (() -> Unit)? = null,
    onDownloadClick: (() -> Unit)? = null,
) {
    val file = item?.file

    Card(
        modifier = modifier
            .fillMaxWidth()
            .padding(all = 8.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 8.dp),
        ) {
            if (file != null) {
                FileIcon(
                    modifier = Modifier
                        .align(alignment = Alignment.CenterHorizontally)
                        .padding(vertical = 8.dp)
                        .size(size = 64.dp),
                    contentType = file.contentType
                )
                Row(
                    modifier = Modifier.align(alignment = Alignment.CenterHorizontally),
                    horizontalArrangement = Arrangement.spacedBy(space = 8.dp)
                ) {
                    onOpenClick?.let {
                        Button(
                            modifier = Modifier.testTag(tag = "file_open"),
                            text = getTranslation(key = "file_open"),
                            loading = opening,
                            enabled = !downloading,
                            onClick = { _ -> it() }
                        )
                    }
                    onDownloadClick?.let {
                        Button(
                            modifier = Modifier.testTag(tag = "file_download"),
                            text = getTranslation(key = "file_download"),
                            loading = downloading,
                            enabled = !opening,
                            onClick = { _ -> it() }
                        )
                    }
                }
                TextField(
                    label = "file_name",
                    value = file.name,
                    editing = enabled,
                    onValueChange = onNameChange,
                    isError = file.name.isBlank()
                )
                BooleanField(
                    modifier = Modifier.testTag(tag = "file_public"),
                    label = "file_public",
                    checked = file.public,
                    editing = enabled,
                    onCheckedChange = onPublicChange
                )
                FieldValue(
                    label = "file_size",
                    value = item.size ?: getTranslation(key = "file_not_uploaded")
                )
                FieldValue(
                    label = "file_content_type",
                    value = file.contentType
                )
                item.userName?.let {
                    FieldValue(
                        modifier = Modifier.testTag(tag = "file_user_name"),
                        label = "file_user_name",
                        value = it
                    )
                }
            }
            MetadataSection(
                entries = persistentListOf(
                    "file_uuid" to file?.uuid?.toString(),
                    "file_user_uuid" to file?.userUuid?.toString(),
                    "file_created_at" to file?.createdAt?.let { getDateTime(utc = it.toString()) },
                    "file_modified_at" to file?.modifiedAt?.let { getDateTime(utc = it.toString()) },
                    "file_deleted_at" to file?.deletedAt?.let { getDateTime(utc = it.toString()) },
                )
            )
        }
    }
}

@PreviewLightDark
@Composable
private fun FileCardPreview() = Preview {
    InjectTranslations(
        translations = mapOf(
            "file_name" to "Name",
            "file_public" to "Public",
            "file_size" to "Size",
            "file_not_uploaded" to "Not uploaded yet",
            "file_content_type" to "Type",
            "file_user_name" to "User Name",
            "file_open" to "Open",
            "file_download" to "Download",
        )
    )
    Column(verticalArrangement = Arrangement.spacedBy(space = 8.dp)) {
        FileCard(
            item = FileItem(
                file = FileMetadata(userUuid = uuid(), modifiedAt = Instant.parse(input = "2026-11-09T10:00:00Z"), name = "Boiler.jpg", contentType = "image/jpeg", public = true),
                size = "1.2 MB",
                userName = "Vitor Ribeiro"
            ),
            onOpenClick = {},
            onDownloadClick = {}
        )
        FileCard(
            item = FileItem(file = FileMetadata(userUuid = uuid(), name = "Safety plan.pdf", contentType = "application/pdf")),
            enabled = true
        )
    }
}

@PreviewLightDark
@Composable
private fun FileCardLoadingPreview() = Preview {
    FileCard()
}
