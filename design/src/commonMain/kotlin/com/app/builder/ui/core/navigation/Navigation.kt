package com.app.builder.ui.core.navigation

import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.PersistentList
import kotlinx.collections.immutable.persistentListOf
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.gestures.rememberScrollableState
import androidx.compose.foundation.gestures.scrollable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.MenuOpen
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.WideNavigationRail
import androidx.compose.material3.WideNavigationRailItem
import androidx.compose.material3.WideNavigationRailValue
import androidx.compose.material3.rememberWideNavigationRailState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.PreviewLightDark
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.app.builder.ui.LocalTypography
import com.app.builder.ui.LocalWindowSize
import com.app.builder.ui.Preview
import com.app.builder.ui.core.button.Button
import com.app.builder.ui.core.button.ButtonStyle
import com.app.builder.ui.core.image.Icon
import com.app.builder.ui.core.list.ListItem
import com.app.builder.ui.core.overlay.Badge
import com.app.builder.ui.core.overlay.BadgedBox
import com.app.builder.ui.core.overlay.ModalBottomSheet
import com.app.builder.ui.core.text.Text
import androidx.compose.ui.Alignment as UiAlignment
import com.app.builder.ui.core.list.LazyColumn as ScrollableLazyColumn

/**
 * Navigation item.
 *
 * @property enabled Whether a specific item is interactive. Defaults to `true`.
 * @property selected Whether a specific item is currently selected. Defaults to `false`.
 * @property text The text label string for a given item. Defaults to blank.
 * @property icon The [ImageVector] asset for a given item. Defaults to null.
 * @property badge An optional composable slot rendering an unread-count or unseen-event indicator anchored to the icon. Defaults to null.
 * @property onClick A callback invoked when an item is selected by the user.
 */
@Stable
data class NavigationItem(
    val enabled: Boolean = true,
    val selected: Boolean = false,
    val text: String = "",
    val icon: ImageVector? = null,
    val badge: (@Composable () -> Unit)? = null,
    val onClick: () -> Unit = {}
)

/**
 * Navigation bar for a persistent and convenient way to switch between destinations.
 *
 * @param modifier The [Modifier] to be applied to the root layout.
 * @param scrollable Whether destinations that do not fit scroll horizontally, starting at the selected one. When `false` they overflow into a "More" entry. Defaults to `false`.
 * @param maxItems The maximum number of destinations rendered directly before the rest overflow into a "More" entry, when not [scrollable]. Defaults to as many destinations as the width of [LocalWindowSize] fits.
 * @param moreText The text label of the entry holding the overflowing destinations.
 * @param items An [ImmutableList] of [NavigationItem]s for each navigation tab.
 */
@Composable
fun NavigationBar(
    modifier: Modifier = Modifier,
    scrollable: Boolean = false,
    maxItems: Int = getNavigationBarMaxItems(),
    moreText: String = "More",
    items: ImmutableList<NavigationItem> = persistentListOf(),
) {
    val typography = LocalTypography.current
    var moreExpanded by remember { mutableStateOf(value = false) }
    val overflows = !scrollable && items.size > maxItems
    val overflowItems = if (overflows) items.drop(n = maxItems - 1) else emptyList()
    val visibleItems = if (overflows) items.take(n = maxItems - 1) else items

    val windowWidth = LocalWindowSize.current.width
    val scrolls = scrollable && BarItemMinWidth * items.size > windowWidth
    val fullItems = (windowWidth / BarItemMinWidth - 0.5f).toInt().coerceAtLeast(minimumValue = 1)
    val itemWidth = maxOf(a = BarItemMinWidth, b = windowWidth / (fullItems + 0.5f))
    val scrollState = rememberNavigationScrollState(items = items, itemSize = itemWidth, viewportSize = windowWidth)

    val barItems: @Composable RowScope.() -> Unit = {
        visibleItems.forEach { item ->
            NavigationBarItem(
                enabled = item.enabled,
                selected = item.selected,
                label = {
                    Text(
                        text = item.text,
                        textAlign = TextAlign.Center,
                        maxLines = 1,
                        marquee = true,
                        style = typography.labelLarge
                    )
                },
                icon = {
                    val iconContent: @Composable () -> Unit = { Icon(imageVector = item.icon, contentDescription = item.text, emptySize = 12.dp) }
                    if (item.badge != null) {
                        BadgedBox(badge = { item.badge.invoke() }, content = { iconContent() })
                    } else {
                        iconContent()
                    }
                },
                onClick = item.onClick,
            )
        }
        if (overflowItems.isNotEmpty()) {
            NavigationBarItem(
                selected = false,
                label = { Text(text = moreText, textAlign = TextAlign.Center, maxLines = 1, marquee = true, style = typography.labelLarge) },
                icon = { Icon(imageVector = Icons.Default.MoreHoriz, contentDescription = moreText) },
                onClick = { moreExpanded = true },
            )
        }
    }

    NavigationBar(modifier = modifier.fillMaxWidth()) {
        if (scrolls) {
            Row(
                modifier = Modifier
                    .weight(weight = 1f)
                    .verticalWheelScroll(state = scrollState)
                    .dragScroll(state = scrollState, orientation = Orientation.Horizontal)
                    .horizontalScroll(state = scrollState)
                    .width(width = itemWidth * items.size),
                content = barItems
            )
        } else {
            barItems()
        }
    }

    if (moreExpanded) NavigationOverflowSheet(items = overflowItems, maxItems = 7, onDismissRequest = { moreExpanded = false })
}

/**
 * Navigation rail for a persistent and convenient way to switch between destinations.
 *
 * @param modifier The [Modifier] to be applied to the root layout.
 * @param overlay Whether the bar should overlay the content. Defaults to `false`.
 * @param expanded Whether the bar is expanded. Defaults to `false`.
 * @param expandable Whether the bar can be expanded. Defaults to `false`.
 * @param scrollable Whether destinations that do not fit scroll vertically, starting at the selected one. When `false` they overflow into a "More" entry. Defaults to `false`.
 * @param maxItems The maximum number of destinations rendered directly before the rest overflow into a "More" entry, when not [scrollable], or `null` for as many destinations as the rail's height fits.
 * @param moreText The text label of the entry holding the overflowing destinations.
 * @param items An [ImmutableList] of [NavigationItem]s for each navigation tab.
 */
@Composable
fun NavigationRail(
    modifier: Modifier = Modifier,
    overlay: Boolean = false,
    expanded: Boolean = false,
    expandable: Boolean = false,
    scrollable: Boolean = false,
    maxItems: Int? = null,
    moreText: String = "More",
    items: ImmutableList<NavigationItem> = persistentListOf(),
) {
    val typography = LocalTypography.current

    var expanded by remember { mutableStateOf(value = expanded) }
    var moreExpanded by remember { mutableStateOf(value = false) }
    BoxWithConstraints(
        modifier = modifier
            .fillMaxHeight()
            .then(
                other = if (!overlay) Modifier else {
                    Modifier.zIndex(zIndex = 1f).layout { measurable, constraints ->
                        val collapsedWidthPx = 96.dp.roundToPx()
                        val placeable = measurable.measure(constraints = constraints.copy(minWidth = 0, maxWidth = Constraints.Infinity))
                        layout(width = collapsedWidthPx, height = placeable.height) { placeable.placeRelative(x = 0, y = 0) }
                    }
                }
            )
    ) {
        val railHeight = if (constraints.hasBoundedHeight) this.maxHeight else LocalWindowSize.current.height
        val itemsHeight = getNavigationRailItemsHeight(railHeight = railHeight, expandable = expandable)
        val fittingItems = maxItems ?: ((itemsHeight + RailItemSpacing) / (RailItemHeight + RailItemSpacing)).toInt().coerceAtLeast(minimumValue = 1)
        val overflows = !scrollable && items.size > fittingItems
        val overflowItems = if (overflows) items.drop(n = fittingItems - 1) else emptyList()
        val visibleItems = if (overflows) items.take(n = fittingItems - 1) else items

        val itemMinHeight by animateDpAsState(targetValue = if (scrollable && !expanded) RailItemHeight else 0.dp)
        val scrollState = rememberNavigationScrollState(
            items = items,
            itemSize = if (expanded) RailExpandedItemHeight else RailItemHeight + RailItemSpacing,
            viewportSize = itemsHeight
        )

        val state = rememberWideNavigationRailState(
            initialValue = if (expanded) WideNavigationRailValue.Expanded else WideNavigationRailValue.Collapsed
        )
        LaunchedEffect(key1 = expanded) {
            if (expanded) state.expand() else state.collapse()
        }

        WideNavigationRail(
            modifier = Modifier
                .fillMaxHeight()
                .clipToBounds()
                .layout { measurable, constraints ->
                    val shift = RailTopShift.roundToPx()
                    val placeable = measurable.measure(
                        constraints = constraints.copy(
                            minHeight = constraints.minHeight + shift,
                            maxHeight = if (constraints.hasBoundedHeight) constraints.maxHeight + shift else constraints.maxHeight
                        )
                    )
                    layout(width = placeable.width, height = placeable.height - shift) { placeable.placeRelative(x = 0, y = -shift) }
                },
            state = state,
            windowInsets = WindowInsets(left = 0, top = 0, right = 0, bottom = 0),
            header = {
                if (expandable) Box(modifier = Modifier.width(width = 96.dp), contentAlignment = UiAlignment.Center) {
                    Button(
                        style = ButtonStyle.TEXT,
                        onClick = { expanded = !expanded },
                        content = { Icon(imageVector = if (expanded) Icons.AutoMirrored.Filled.MenuOpen else Icons.Default.Menu) }
                    )
                }
            }
        ) {
            val railItems: @Composable () -> Unit = {
                visibleItems.forEach { item ->
                    WideNavigationRailItem(
                        modifier = Modifier.heightIn(min = itemMinHeight),
                        enabled = item.enabled,
                        selected = item.selected,
                        railExpanded = expanded,
                        label = {
                            Text(
                                text = item.text,
                                textAlign = TextAlign.Center,
                                maxLines = 1,
                                marquee = true,
                                style = typography.labelLarge
                            )
                        },
                        icon = {
                            val iconContent: @Composable () -> Unit = { Icon(imageVector = item.icon, contentDescription = item.text, emptySize = 12.dp) }
                            if (item.badge != null) {
                                BadgedBox(badge = { item.badge.invoke() }, content = { iconContent() })
                            } else {
                                iconContent()
                            }
                        },
                        onClick = item.onClick,
                    )
                }
                if (overflowItems.isNotEmpty()) {
                    WideNavigationRailItem(
                        modifier = Modifier.heightIn(min = itemMinHeight),
                        selected = false,
                        railExpanded = expanded,
                        label = { Text(text = moreText, textAlign = TextAlign.Center, maxLines = 1, marquee = true, style = typography.labelLarge) },
                        icon = { Icon(imageVector = Icons.Default.MoreVert, contentDescription = moreText) },
                        onClick = { moreExpanded = true },
                    )
                }
            }
            if (scrollable) {
                Column(
                    modifier = Modifier
                        .dragScroll(state = scrollState, orientation = Orientation.Vertical)
                        .verticalScroll(state = scrollState),
                    verticalArrangement = Arrangement.spacedBy(space = if (expanded) 0.dp else RailItemSpacing)
                ) {
                    railItems()
                    if (expandable) Spacer(modifier = Modifier.height(height = RailHeaderSpacing))
                }
            } else {
                railItems()
            }
        }

        if (moreExpanded) NavigationOverflowSheet(items = overflowItems, maxItems = 7, onDismissRequest = { moreExpanded = false })
    }
}

/**
 * Calculates how many [NavigationBar] items the width of [LocalWindowSize] fits.
 *
 * @return The number of items, at least `1`.
 */
@Composable
private fun getNavigationBarMaxItems(): Int = (LocalWindowSize.current.width / BarItemMinWidth).toInt().coerceAtLeast(minimumValue = 1)

/**
 * Calculates the height left for [NavigationRail] items in a rail of [railHeight], below the rail's top padding less [RailTopShift] and the expand button.
 *
 * @param railHeight The height of the rail.
 * @param expandable Whether the rail shows the expand button above its items.
 * @return The height available to the items.
 */
private fun getNavigationRailItemsHeight(railHeight: Dp, expandable: Boolean): Dp =
    railHeight - (RailTopPadding - RailTopShift) - if (expandable) RailHeaderHeight else 0.dp

/**
 * Remembers the [ScrollState] of a scrolling [NavigationBar] or [NavigationRail]. It starts with the selected item centered and animates to the newly selected item when the selection changes.
 *
 * @param items The [NavigationItem]s laid out along the scroll axis.
 * @param itemSize The size each item takes along the scroll axis, including the space to the next one.
 * @param viewportSize The expected size of the scrolling area along the scroll axis, used until the measured one is known.
 * @return The [ScrollState] to apply to the items' container.
 */
@Composable
private fun rememberNavigationScrollState(items: List<NavigationItem>, itemSize: Dp, viewportSize: Dp): ScrollState {
    val index = items.indexOfFirst { it.selected }
    val itemSizePx = with(receiver = LocalDensity.current) { itemSize.roundToPx() }
    val viewportSizePx = with(receiver = LocalDensity.current) { viewportSize.roundToPx() }

    fun centeredOffset(viewport: Int): Int = (index * itemSizePx - (viewport - itemSizePx) / 2).coerceAtLeast(minimumValue = 0)

    val scrollState = rememberScrollState(initial = if (index >= 0) centeredOffset(viewport = viewportSizePx) else 0)
    LaunchedEffect(key1 = index, key2 = itemSizePx) {
        if (index >= 0) scrollState.animateScrollTo(value = centeredOffset(viewport = scrollState.viewportSize.takeIf { it > 0 } ?: viewportSizePx))
    }
    return scrollState
}

/**
 * Scrolls the [state] by the distance a pointer is dragged along the [orientation], for pointers the scroll container does not follow, such as a mouse.
 *
 * @param state The [ScrollState] to scroll.
 * @param orientation The axis the [state] scrolls along.
 */
@Composable
private fun Modifier.dragScroll(state: ScrollState, orientation: Orientation): Modifier =
    draggable(state = rememberDraggableState { delta -> state.dispatchRawDelta(delta = -delta) }, orientation = orientation)

/**
 * Scrolls the horizontally scrolling [state] with vertical scroll input, such as a mouse wheel.
 *
 * @param state The [ScrollState] to scroll.
 */
@Composable
private fun Modifier.verticalWheelScroll(state: ScrollState): Modifier =
    scrollable(state = rememberScrollableState { delta -> -state.dispatchRawDelta(delta = -delta) }, orientation = Orientation.Vertical)

/** The narrowest a [NavigationBar] item gets before destinations overflow. */
private val BarItemMinWidth = 80.dp

/** The space above the first element of a [WideNavigationRail]. */
private val RailTopPadding = 44.dp

/** How far a [NavigationRail] moves its content up, into the space Material leaves above its first element. */
private val RailTopShift = 32.dp

/** The height the expand button takes in a [NavigationRail], including the space below it. */
private val RailHeaderHeight = 88.dp

/** The space between the expand button of a [NavigationRail] and its first item. */
private val RailHeaderSpacing = 40.dp

/** The height of a collapsed [NavigationRail] item. */
private val RailItemHeight = 64.dp

/** The space between two collapsed [NavigationRail] items. */
private val RailItemSpacing = 4.dp

/** The height of an expanded [NavigationRail] item. */
private val RailExpandedItemHeight = 56.dp

/**
 * A [ModalBottomSheet] listing destinations that overflowed a [NavigationBar] or [NavigationRail].
 *
 * @param items An [ImmutableList] of [NavigationItem]s for each navigation tab.
 * @param maxItems The maximum number of destinations for the overflow to show in full screen.
 * @param onDismissRequest Callback invoked when the overlay is dismissed by tapping outside or dragging down completely.
 */
@Composable
private fun NavigationOverflowSheet(items: List<NavigationItem>, maxItems: Int, onDismissRequest: () -> Unit) {
    ModalBottomSheet(onDismissRequest = onDismissRequest, fullScreen = items.size > maxItems) {
        ScrollableLazyColumn {
            items(items = items) { item ->
                ListItem(
                    modifier = Modifier.clickable(enabled = item.enabled) {
                        item.onClick()
                        onDismissRequest()
                    },
                    headlineText = item.text,
                    leadingContent = { Icon(imageVector = item.icon, contentDescription = item.text) }
                )
            }
        }
    }
}

/**
 * Builds the sample navigation items used by the previews.
 *
 * @return The sample [NavigationItem]s, with the selected one tracked across recompositions.
 */
@Composable
private fun getPreviewItems(): PersistentList<NavigationItem> {
    var selectedIndex by remember { mutableIntStateOf(value = 0) }
    val labels = listOf(
        "Home",
        "Search",
        "",
        "Notifications",
        "Messages",
        "Profile",
        "Settings",
        "Favorites",
        "History",
        "Help"
    )
    return persistentListOf(
        *labels.mapIndexed { index, label ->
            NavigationItem(
                text = label,
                icon = Icons.Default.Apps,
                selected = index == selectedIndex,
                onClick = { selectedIndex = index },
                badge = if (index == 4) {
                    { Badge(text = "3") }
                } else null
            )
        }.toTypedArray()
    )
}

@PreviewLightDark
@Composable
private fun NavigationBarPreview() = Preview {
    NavigationBar(items = getPreviewItems())
}

@PreviewLightDark
@Composable
private fun NavigationBarScrollablePreview() = Preview {
    NavigationBar(scrollable = true, items = getPreviewItems())
}

@PreviewLightDark
@Composable
private fun NavigationRailPreview() = Preview {
    NavigationRail(
        overlay = false,
        expanded = false,
        expandable = false,
        items = getPreviewItems(),
    )
}

@PreviewLightDark
@Composable
private fun NavigationRailScrollablePreview() = Preview {
    NavigationRail(
        overlay = false,
        expanded = false,
        expandable = false,
        scrollable = true,
        items = getPreviewItems(),
    )
}

@PreviewLightDark
@Composable
private fun NavigationRailExpandedPreview() = Preview {
    NavigationRail(
        overlay = false,
        expanded = true,
        expandable = false,
        items = getPreviewItems(),
    )
}

@PreviewLightDark
@Composable
private fun NavigationRailExpandablePreview() = Preview {
    NavigationRail(
        overlay = false,
        expanded = false,
        expandable = true,
        items = getPreviewItems(),
    )
}

@PreviewLightDark
@Composable
private fun NavigationRailOverlayPreview() = Preview {
    NavigationRail(
        overlay = true,
        expanded = false,
        expandable = false,
        items = getPreviewItems(),
    )
}

@PreviewLightDark
@Composable
private fun NavigationRailOverlayExpandedPreview() = Preview {
    NavigationRail(
        overlay = true,
        expanded = true,
        expandable = false,
        items = getPreviewItems(),
    )
}

@PreviewLightDark
@Composable
private fun NavigationRailOverlayExpandablePreview() = Preview {
    NavigationRail(
        overlay = true,
        expanded = false,
        expandable = true,
        items = getPreviewItems(),
    )
}
