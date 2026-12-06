package com.app.builder.ui.component.list

import kotlinx.collections.immutable.ImmutableList
import kotlinx.coroutines.flow.first
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow

/**
 * Scrolls the list to the item identified by [key] when that item is not fully visible.
 * Each key scrolls the list once, as soon as its item is in [items].
 *
 * @param <T> The type of the items.
 * @param state The state of the list to scroll.
 * @param items The items shown by the list, in the order they are shown.
 * @param key The key of the item to scroll to, or `null` for none.
 * @param itemKey Returns the key of an item.
 */
@Composable
internal fun <T> ScrollToItem(
    state: LazyListState,
    items: ImmutableList<T>,
    key: String?,
    itemKey: (T) -> String
) {
    var scrolledKey by rememberSaveable { mutableStateOf<String?>(value = null) }
    val index by rememberUpdatedState(newValue = remember(items, key) { if (key == null) -1 else items.indexOfFirst { itemKey(it) == key } })
    val listed = index >= 0

    LaunchedEffect(key1 = key, key2 = listed) {
        if (key == null || !listed || key == scrolledKey) return@LaunchedEffect
        val layoutInfo = snapshotFlow { state.layoutInfo }.first { it.visibleItemsInfo.isNotEmpty() }
        val itemIndex = index.takeIf { it >= 0 } ?: return@LaunchedEffect
        val item = layoutInfo.visibleItemsInfo.firstOrNull { it.index == itemIndex }
        val visible = item != null && item.offset >= 0 && item.offset + item.size <= layoutInfo.viewportEndOffset - layoutInfo.afterContentPadding
        if (!visible) state.animateScrollToItem(index = itemIndex)
        scrolledKey = key
    }
}
