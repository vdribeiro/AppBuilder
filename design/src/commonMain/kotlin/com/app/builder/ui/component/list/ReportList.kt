package com.app.builder.ui.component.list

import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.tooling.preview.PreviewLightDark
import com.app.builder.ui.InjectTranslations
import com.app.builder.ui.Preview
import com.app.builder.ui.core.image.Icon
import com.app.builder.ui.core.list.LazyColumn
import com.app.builder.ui.getTranslation

/**
 * Report list, showing a row for each kind of report.
 *
 * @param modifier The [Modifier] to be applied to the root layout.
 * @param items An [ImmutableList] of [ReportItem]s.
 * @param onClick A callback invoked when an item is selected by the user.
 */
@Composable
fun ReportList(
    modifier: Modifier = Modifier,
    items: ImmutableList<ReportItem> = persistentListOf(),
    onClick: (ReportItem) -> Unit = {}
) {
    LazyColumn(
        modifier = modifier
            .testTag(tag = "report_list")
            .fillMaxSize(),
        horizontalAlignment = Alignment.Start,
    ) {
        itemsIndexed(items = items, key = { _, item -> item.name }) { index, item ->
            EntityRow(
                modifier = Modifier
                    .testTag(tag = "report_row_$index")
                    .clickable { onClick(item) },
                selected = item.selected,
                headline = getTranslation(key = item.name),
                supporting = item.description?.let { getTranslation(key = it) },
                leadingContent = item.icon?.let { icon -> { Icon(imageVector = icon) } }
            )
        }
    }
}

/**
 * Report item.
 *
 * @property name The name of the report, translated. It identifies the report in the list.
 * @property description The description of the report, translated. Defaults to `null`.
 * @property icon The icon of the report. Defaults to `null`.
 * @property selected Whether the report is the one currently open.
 */
@Stable
data class ReportItem(
    val name: String,
    val description: String? = null,
    val icon: ImageVector? = null,
    val selected: Boolean = false,
)

@PreviewLightDark
@Composable
private fun ReportListPreview() = Preview {
    InjectTranslations(
        translations = mapOf(
            "report_working_hours" to "Working hours",
            "report_working_hours_description" to "Hours worked by a user between two dates",
        )
    )
    ReportList(
        items = persistentListOf(
            ReportItem(
                name = "report_working_hours",
                description = "report_working_hours_description",
                icon = Icons.Default.Schedule,
                selected = true
            )
        )
    )
}
