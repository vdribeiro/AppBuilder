package com.app.builder.ui.core.list

import kotlin.math.abs
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DragIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.tooling.preview.PreviewLightDark
import androidx.compose.ui.zIndex
import com.app.builder.ui.Preview
import com.app.builder.ui.core.image.Icon

/** The scope of an item of a [ReorderableColumn]. */
interface ReorderableItemScope {

    /** Whether the item is being dragged. */
    val dragging: Boolean

    /**
     * Makes this element the handle that drags the item.
     *
     * @return The [Modifier] with the drag gesture.
     */
    fun Modifier.dragHandle(): Modifier
}

/**
 * A column whose items are moved by dragging their handle. The dragged item follows the pointer above the others and takes the place of each item it passes the middle of.
 * The new order is kept inside the column while dragging and handed to [onReorder] when the drag ends; a canceled drag restores [items], and new [items] replace the order while no item is dragged.
 *
 * @param modifier The [Modifier] to be applied to the column.
 * @param items The items, in display order.
 * @param key Gives the unique and stable key of an item.
 * @param onReorder Callback invoked with every item in the new order when a drag ends with the items in a different order.
 * @param itemContent The content of an item, given the item and its index, with [ReorderableItemScope.dragHandle] marking the element that drags it.
 */
@Composable
fun <T> ReorderableColumn(
    modifier: Modifier = Modifier,
    items: ImmutableList<T>,
    key: (T) -> Any,
    onReorder: (ImmutableList<T>) -> Unit = {},
    itemContent: @Composable ReorderableItemScope.(item: T, index: Int) -> Unit,
) {
    var order by remember { mutableStateOf(value = items.toList()) }
    var draggedKey by remember { mutableStateOf<Any?>(value = null) }
    var offset by remember { mutableFloatStateOf(value = 0f) }
    val heights = remember { mutableStateMapOf<Any, Int>() }
    val currentItems by rememberUpdatedState(newValue = items)
    val currentKey by rememberUpdatedState(newValue = key)
    val currentOnReorder by rememberUpdatedState(newValue = onReorder)

    LaunchedEffect(key1 = items) {
        if (draggedKey == null) order = items.toList()
    }

    /** Moves the dragged item past each neighbour whose middle the drag offset has crossed, at most once per item, keeping the item under the pointer. */
    fun swapPastNeighbours() {
        repeat(times = order.size) {
            val index = order.indexOfFirst { currentKey(it) == draggedKey }
            val neighbour = if (offset > 0) index + 1 else index - 1
            val height = order.getOrNull(index = neighbour)?.let { heights[currentKey(it)] }
            if (index < 0 || height == null || abs(x = offset) <= height / 2f) return
            order = order.toMutableList().apply { add(index = neighbour, element = removeAt(index = index)) }
            offset += if (offset > 0) -height else height
        }
    }

    /**
     * Ends the drag, handing the new order to [onReorder] when [commit] is `true` and it differs from the items, or restoring the items otherwise.
     *
     * @param commit Whether the drag ended rather than being canceled.
     */
    fun endDrag(commit: Boolean) {
        draggedKey = null
        offset = 0f
        if (commit && order != currentItems) currentOnReorder(order.toImmutableList()) else order = currentItems
    }

    Column(modifier = modifier) {
        order.forEachIndexed { index, item ->
            val itemKey = key(item)
            key(itemKey) {
                val dragging = itemKey == draggedKey
                val scope = remember(itemKey, dragging) {
                    object: ReorderableItemScope {
                        override val dragging: Boolean = dragging

                        override fun Modifier.dragHandle(): Modifier = pointerInput(itemKey) {
                            detectDragGestures(
                                onDragStart = {
                                    draggedKey = itemKey
                                    offset = 0f
                                },
                                onDragEnd = { endDrag(commit = true) },
                                onDragCancel = { endDrag(commit = false) },
                                onDrag = { change, amount ->
                                    change.consume()
                                    offset += amount.y
                                    swapPastNeighbours()
                                },
                            )
                        }
                    }
                }
                Box(
                    modifier = Modifier
                        .onSizeChanged { heights[itemKey] = it.height }
                        .zIndex(zIndex = if (dragging) 1f else 0f)
                        .graphicsLayer { translationY = if (dragging) offset else 0f }
                ) {
                    scope.itemContent(item, index)
                }
            }
        }
    }
}

@PreviewLightDark
@Composable
private fun ReorderableColumnPreview() = Preview {
    var items by remember { mutableStateOf<ImmutableList<String>>(value = persistentListOf("First", "Second", "Third")) }
    ReorderableColumn(
        items = items,
        key = { it },
        onReorder = { items = it },
    ) { item, _ ->
        ListItem(
            selected = dragging,
            headlineText = item,
            trailingContent = { Icon(modifier = Modifier.dragHandle(), imageVector = Icons.Filled.DragIndicator) },
        )
    }
}
