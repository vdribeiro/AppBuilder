package com.app.builder.ui.component.container

import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.TouchApp
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.PreviewLightDark
import androidx.compose.ui.unit.dp
import com.app.builder.ui.LocalTypography
import com.app.builder.ui.Preview
import com.app.builder.ui.core.card.Card
import com.app.builder.ui.core.image.Icon
import com.app.builder.ui.core.text.Text
import com.app.builder.ui.getTranslation

/**
 * A cell of the [IconGrid] grid.
 *
 * @property name The translation key of the cell's name, also the test tag of the cell.
 * @property icon The cell's icon.
 * @property detail A line of text shown as it is under the name, or `null` to show none.
 */
@Immutable
data class IconGridCell(
    val name: String,
    val icon: ImageVector,
    val detail: String? = null,
)

/**
 * A scrollable grid of square cells, each showing an icon over its name, filling the available width, with as many columns as fit.
 *
 * @param modifier The [Modifier] to be applied to the root layout.
 * @param cells The cells of the grid.
 * @param onCellClick Callback invoked with a cell's [IconGridCell.name] when it is clicked.
 */
@Composable
fun IconGrid(
    modifier: Modifier = Modifier,
    cells: ImmutableList<IconGridCell> = persistentListOf(),
    onCellClick: (String) -> Unit = {},
) {
    val typography = LocalTypography.current

    BoxWithConstraints(modifier = modifier.fillMaxWidth()) {
        val columns = ((maxWidth + SPACING) / (MIN_CELL_SIZE + SPACING)).toInt().coerceAtMost(maximumValue = cells.size).coerceAtLeast(minimumValue = 1)

        Column(
            modifier = Modifier.verticalScroll(state = rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(space = SPACING),
        ) {
            cells.chunked(size = columns).forEach { row ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(space = SPACING),
                ) {
                    row.forEach { cell ->
                        Card(
                            modifier = Modifier
                                .testTag(tag = cell.name)
                                .weight(weight = 1f)
                                .aspectRatio(ratio = 1f)
                                .clickable { onCellClick(cell.name) },
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(all = 8.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(space = 4.dp, alignment = Alignment.CenterVertically),
                            ) {
                                Icon(modifier = Modifier.size(size = 40.dp), imageVector = cell.icon)
                                Text(text = getTranslation(key = cell.name), textAlign = TextAlign.Center, maxLines = 2, style = typography.labelMedium)
                                cell.detail?.let { Text(modifier = Modifier.testTag(tag = "${cell.name}_detail"), text = it, maxLines = 1, style = typography.labelSmall) }
                            }
                        }
                    }
                    repeat(times = columns - row.size) { Spacer(modifier = Modifier.weight(weight = 1f)) }
                }
            }
        }
    }
}

/** The smallest side of a cell, deciding how many columns fit. */
private val MIN_CELL_SIZE = 120.dp

/** The space between cells. */
private val SPACING = 16.dp

@PreviewLightDark
@Composable
private fun IconGridPreview() = Preview {
    IconGrid(
        cells = persistentListOf(
            IconGridCell(name = "Credits", icon = Icons.Default.Movie),
            IconGridCell(name = "Stacker", icon = Icons.Default.Layers, detail = "Best: 12"),
            IconGridCell(name = "Clicker", icon = Icons.Default.TouchApp),
            IconGridCell(name = "Mayhem", icon = Icons.Default.Build),
        ),
    )
}
