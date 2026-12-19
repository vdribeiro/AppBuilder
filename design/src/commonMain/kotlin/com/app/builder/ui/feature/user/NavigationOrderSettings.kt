package com.app.builder.ui.feature.user

import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Apartment
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Home
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.tooling.preview.PreviewLightDark
import androidx.compose.ui.unit.dp
import com.app.builder.ui.LocalTypography
import com.app.builder.ui.Preview
import com.app.builder.ui.core.button.Button
import com.app.builder.ui.core.button.ButtonStyle
import com.app.builder.ui.core.card.Card
import com.app.builder.ui.core.divider.Divider
import com.app.builder.ui.core.image.Icon
import com.app.builder.ui.core.list.LazyColumn
import com.app.builder.ui.core.list.ListItem
import com.app.builder.ui.core.text.Text
import com.app.builder.ui.getTranslation

/**
 * A route row of the [NavigationOrderSettings].
 *
 * @property name The translation key of the route's name, also the test tag of its row.
 * @property icon The icon of the route.
 */
@Immutable
data class NavigationOrderItem(
    val name: String,
    val icon: ImageVector,
)

/**
 * A group of route rows of the [NavigationOrderSettings], reordered only among themselves.
 *
 * @property title The translation key of the group's title.
 * @property items The route rows, in display order.
 */
@Immutable
data class NavigationOrderGroup(
    val title: String,
    val items: ImmutableList<NavigationOrderItem>,
)

/**
 * The navigation order settings: a section per route group, with buttons moving each route up or down within its group, followed by a button restoring the default order.
 *
 * @param modifier The [Modifier] to be applied to the root layout.
 * @param groups The route groups, leaving out the empty ones.
 * @param onMoveUp Callback invoked with a route's [NavigationOrderItem.name] when its move up button is clicked.
 * @param onMoveDown Callback invoked with a route's [NavigationOrderItem.name] when its move down button is clicked.
 * @param onResetClick Callback invoked when the reset button is clicked.
 */
@Composable
fun NavigationOrderSettings(
    modifier: Modifier = Modifier,
    groups: ImmutableList<NavigationOrderGroup> = persistentListOf(),
    onMoveUp: (String) -> Unit = {},
    onMoveDown: (String) -> Unit = {},
    onResetClick: () -> Unit = {},
) {
    LazyColumn(
        modifier = modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(space = 24.dp),
    ) {
        groups.forEach { group ->
            item(key = group.title) {
                NavigationOrderSection(title = group.title) {
                    group.items.forEachIndexed { index, item ->
                        if (index > 0) Divider()
                        ListItem(
                            modifier = Modifier.testTag(tag = item.name),
                            headlineText = getTranslation(key = item.name),
                            leadingContent = { Icon(imageVector = item.icon) },
                            trailingContent = {
                                Row {
                                    Button(
                                        modifier = Modifier.testTag(tag = "${item.name}_up"),
                                        style = ButtonStyle.TEXT,
                                        enabled = index > 0,
                                        content = { Icon(imageVector = Icons.Filled.ArrowUpward, contentDescription = getTranslation(key = "navigation_order_move_up")) },
                                        onClick = { onMoveUp(item.name) },
                                    )
                                    Button(
                                        modifier = Modifier.testTag(tag = "${item.name}_down"),
                                        style = ButtonStyle.TEXT,
                                        enabled = index < group.items.lastIndex,
                                        content = { Icon(imageVector = Icons.Filled.ArrowDownward, contentDescription = getTranslation(key = "navigation_order_move_down")) },
                                        onClick = { onMoveDown(item.name) },
                                    )
                                }
                            },
                        )
                    }
                }
            }
        }
        if (groups.isNotEmpty()) item(key = "reset") {
            Button(
                modifier = Modifier.testTag(tag = "navigation_order_reset"),
                text = getTranslation(key = "navigation_order_reset"),
                onClick = { onResetClick() },
            )
        }
    }
}

/**
 * A titled group of route rows, rendered as a [Card] of stacked rows.
 *
 * @param modifier The [Modifier] to be applied to the section's layout.
 * @param title The translation key of the section's title, shown above the card.
 * @param content The section's rows, executing inside the card's sequential [ColumnScope].
 */
@Composable
private fun NavigationOrderSection(
    modifier: Modifier = Modifier,
    title: String,
    content: @Composable ColumnScope.() -> Unit,
) {
    val typography = LocalTypography.current

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(space = 8.dp),
    ) {
        Text(text = getTranslation(key = title), style = typography.titleMedium)
        Card(content = content)
    }
}

@PreviewLightDark
@Composable
private fun NavigationOrderSettingsPreview() = Preview {
    NavigationOrderSettings(
        groups = persistentListOf(
            NavigationOrderGroup(
                title = "App",
                items = persistentListOf(
                    NavigationOrderItem(name = "Home", icon = Icons.Filled.Home),
                    NavigationOrderItem(name = "Equipments", icon = Icons.Filled.Build),
                    NavigationOrderItem(name = "Buildings", icon = Icons.Filled.Apartment),
                ),
            ),
        ),
    )
}
