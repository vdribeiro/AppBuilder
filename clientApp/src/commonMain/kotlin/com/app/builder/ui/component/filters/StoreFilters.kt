package com.app.builder.ui.component.filters

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.tooling.preview.PreviewLightDark
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.app.builder.ui.Preview
import com.app.builder.ui.component.bar.Filters
import com.app.builder.ui.component.bar.FiltersButton
import com.app.builder.ui.store.Store
import com.app.builder.ui.store.previewStore

/**
 * The button expanding and collapsing the filters of [filtersStore].
 *
 * @param filtersStore Store holding the list filters.
 */
@Composable
fun StoreFiltersButton(filtersStore: Store<FiltersState, FiltersAction>) {
    val filters by filtersStore.stateFlow.collectAsStateWithLifecycle()
    FiltersButton(
        expanded = filters.filtersExpanded,
        onClick = { filtersStore.send(action = FiltersAction.ExpandFilters(expanded = it)) }
    )
}

/**
 * The search, sorting and property filters of [filtersStore], applying every change to it.
 *
 * @param filtersStore Store holding the list filters.
 * @param showMineToggle Whether to offer the toggle showing only the items of the current user, when the filters offer it too.
 * @param showDeletedToggle Whether to offer the deleted items toggle, when the filters offer it too.
 * @param count Number of items shown, or `null` to show the count the list saved in the filters of [filtersStore].
 */
@Composable
fun RowScope.StoreFilters(filtersStore: Store<FiltersState, FiltersAction>, showMineToggle: Boolean = true, showDeletedToggle: Boolean = true, count: Int? = null) {
    val filters by filtersStore.stateFlow.collectAsStateWithLifecycle()
    Filters(
        count = count ?: filters.count,
        properties = filters.properties,
        search = filters.search,
        searchExpanded = filters.searchExpanded,
        onSearchExpandClick = { filtersStore.send(action = FiltersAction.ExpandSearch(expanded = it)) },
        onSearch = { filtersStore.send(action = FiltersAction.Search(search = it)) },
        searchableProperties = filters.searchableProperties,
        onSearchablePropertiesChange = { filtersStore.send(action = FiltersAction.ToggleSearchableProperty(property = it)) },
        sortAscending = filters.sortAscending,
        onSortAscendingClick = { filtersStore.send(action = FiltersAction.SelectSortOrder(ascending = it)) },
        sortProperty = filters.sortProperty,
        onSelectSortProperty = { filtersStore.send(action = FiltersAction.SelectSortProperty(property = it)) },
        visibleProperties = filters.visibleProperties,
        onVisiblePropertiesChange = { filtersStore.send(action = FiltersAction.ToggleVisibleProperty(property = it)) },
        showMine = filters.showMine,
        onShowMineClick = if (showMineToggle && filters.showMineToggle) {
            { filtersStore.send(action = FiltersAction.ShowMine(showMine = it)) }
        } else null,
        showDeleted = filters.showDeleted,
        onShowDeletedClick = if (showDeletedToggle && filters.showDeletedToggle) {
            { filtersStore.send(action = FiltersAction.ShowDeleted(showDeleted = it)) }
        } else null,
    )
}

@PreviewLightDark
@Composable
private fun StoreFiltersButtonPreview() = Preview {
    StoreFiltersButton(filtersStore = previewStore(initialState = FiltersState()))
}

@PreviewLightDark
@Composable
private fun StoreFiltersPreview() = Preview {
    Row {
        StoreFilters(filtersStore = previewStore(initialState = FiltersState(filtersExpanded = true, count = 12)))
    }
}
