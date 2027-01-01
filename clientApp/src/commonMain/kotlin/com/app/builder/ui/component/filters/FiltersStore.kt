package com.app.builder.ui.component.filters

import kotlinx.collections.immutable.ImmutableMap
import kotlinx.collections.immutable.toPersistentList
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.mapNotNull
import com.app.builder.core.kotlin.toggled
import com.app.builder.core.telemetry.Telemetry
import com.app.builder.data.storage.file.ActionBarFile
import com.app.builder.ui.store.Store

/**
 * Store holding the search, sorting and property filters of a list, persisting them and following every change to the persisted file.
 * It starts from the file's cached value when there is one, so the filters show as persisted from the first frame.
 *
 * @param state Initial filters state.
 * @property actionBarFile File the filters are persisted to, or `null` to keep them in memory only.
 * @property defaults Filters used when [actionBarFile] holds nothing yet.
 */
class FiltersStore(
    state: FiltersState,
    private val actionBarFile: ActionBarFile? = null,
    private val defaults: ActionBarFile.Data = ActionBarFile.Data(),
): Store<FiltersState, FiltersAction>(initialState = state) {
    init {
        actionBarFile?.cachedValue?.let { persisted -> updateState { it.withData(data = persisted.withDefaults()) } }
        setup()
    }

    override fun reducer(state: FiltersState, action: FiltersAction) {
        super.reducer(state, action)
        when (action) {
            is FiltersAction.ExpandFilters -> expandFilters(action = action)
            is FiltersAction.ExpandSearch -> expandSearch(action = action)
            is FiltersAction.Search -> search(action = action)
            is FiltersAction.ToggleSearchableProperty -> toggleSearchableProperty(state = state, action = action)
            is FiltersAction.SelectSortOrder -> selectSortOrder(action = action)
            is FiltersAction.SelectSortProperty -> selectSortProperty(action = action)
            is FiltersAction.ToggleVisibleProperty -> toggleVisibleProperty(state = state, action = action)
            is FiltersAction.ShowMine -> showMine(action = action)
            is FiltersAction.ShowDeleted -> showDeleted(action = action)
        }
    }

    /**
     * Completes the persisted filters with the [defaults] and follows the file, so every store on the same file stays in step.
     *
     * @return The [Job] representing this execution.
     */
    private fun setup(): Job = launch(id = "setup") {
        Telemetry.info(tag = TAG, message = "Setup")

        actionBarFile?.run {
            val persisted = load()
            val data = persisted.withDefaults()
            if (data != persisted) save { data }
            updateState { it.withData(data = data) }

            cache().mapNotNull { it }.distinctUntilChanged().observe(id = "filters_data") { data ->
                updateState { it.withData(data = data) }
            }
        }

        Telemetry.info(tag = TAG, message = "Setup complete")
    }

    /**
     * Backfills every value this payload is missing with the [defaults], so a payload persisted before a value existed does not leave the list unsorted or unsearchable.
     *
     * @return The persisted payload completed with the [defaults], or the [defaults] when nothing is persisted yet.
     */
    private fun ActionBarFile.Data?.withDefaults(): ActionBarFile.Data = when (this) {
        null -> defaults
        else -> copy(
            searchableProperties = searchableProperties.ifEmpty { defaults.searchableProperties },
            sortProperty = sortProperty.ifBlank { defaults.sortProperty },
            visibleProperties = visibleProperties.ifEmpty { defaults.visibleProperties }
        )
    }

    /**
     * Applies the persisted filters.
     *
     * @param data The persisted filters.
     * @return This state with the search, sorting, property filters and expansions of [data].
     */
    private fun FiltersState.withData(data: ActionBarFile.Data): FiltersState = copy(
        search = data.search,
        searchExpanded = data.searchExpanded,
        searchableProperties = data.searchableProperties.toPersistentList(),
        sortAscending = data.sortAscending,
        sortProperty = data.sortProperty,
        visibleProperties = data.visibleProperties.toPersistentList(),
        showMine = data.showMine,
        showDeleted = data.showDeleted,
        filtersExpanded = data.filtersExpanded,
        count = data.count,
    )

    /**
     * Applies and persists whether the filters are expanded.
     *
     * @param action Action carrying whether the filters are expanded.
     * @return The [Job] representing this execution.
     */
    private fun expandFilters(action: FiltersAction.ExpandFilters): Job = launch(id = "expandFilters") {
        updateState { it.copy(filtersExpanded = action.expanded) }
        actionBarFile?.save { (it ?: defaults).copy(filtersExpanded = action.expanded) }
    }

    /**
     * Applies and persists whether the search input is open.
     *
     * @param action Action carrying whether the search input is open.
     * @return The [Job] representing this execution.
     */
    private fun expandSearch(action: FiltersAction.ExpandSearch): Job = launch(id = "expandSearch") {
        updateState { it.copy(searchExpanded = action.expanded) }
        actionBarFile?.save { (it ?: defaults).copy(searchExpanded = action.expanded) }
    }

    /**
     * Applies and persists the current search query.
     *
     * @param action Action carrying the new search query text.
     * @return The [Job] representing this execution.
     */
    private fun search(action: FiltersAction.Search): Job = launch(id = "search") {
        updateState { it.copy(search = action.search) }
        actionBarFile?.save { (it ?: defaults).copy(search = action.search) }
    }

    /**
     * Adds or removes a property from the searchable ones, then persists the result.
     *
     * @param state Current filters state.
     * @param action Action carrying the key of the property to toggle.
     * @return The [Job] representing this execution.
     */
    private fun toggleSearchableProperty(state: FiltersState, action: FiltersAction.ToggleSearchableProperty): Job = launch(id = "toggleSearchableProperty") {
        val searchableProperties = state.searchableProperties.toggled(element = action.property).toPersistentList()
        updateState { it.copy(searchableProperties = searchableProperties) }
        actionBarFile?.save { (it ?: defaults).copy(searchableProperties = searchableProperties) }
    }

    /**
     * Applies and persists the direction the list is sorted in.
     *
     * @param action Action carrying the new sort direction.
     * @return The [Job] representing this execution.
     */
    private fun selectSortOrder(action: FiltersAction.SelectSortOrder): Job = launch(id = "selectSortOrder") {
        updateState { it.copy(sortAscending = action.ascending) }
        actionBarFile?.save { (it ?: defaults).copy(sortAscending = action.ascending) }
    }

    /**
     * Applies and persists the property the list is sorted by.
     *
     * @param action Action carrying the key of the property to sort by.
     * @return The [Job] representing this execution.
     */
    private fun selectSortProperty(action: FiltersAction.SelectSortProperty): Job = launch(id = "selectSortProperty") {
        updateState { it.copy(sortProperty = action.property) }
        actionBarFile?.save { (it ?: defaults).copy(sortProperty = action.property) }
    }

    /**
     * Adds or removes a property from the visible ones, then persists the result.
     *
     * @param state Current filters state.
     * @param action Action carrying the key of the property to toggle.
     * @return The [Job] representing this execution.
     */
    private fun toggleVisibleProperty(state: FiltersState, action: FiltersAction.ToggleVisibleProperty): Job = launch(id = "toggleVisibleProperty") {
        val visibleProperties = state.visibleProperties.toggled(element = action.property).toPersistentList()
        updateState { it.copy(visibleProperties = visibleProperties) }
        actionBarFile?.save { (it ?: defaults).copy(visibleProperties = visibleProperties) }
    }

    /**
     * Applies and persists whether only the items of the current user are shown.
     *
     * @param action Action carrying whether only the items of the current user are shown.
     * @return The [Job] representing this execution.
     */
    private fun showMine(action: FiltersAction.ShowMine): Job = launch(id = "showMine") {
        updateState { it.copy(showMine = action.showMine) }
        actionBarFile?.save { (it ?: defaults).copy(showMine = action.showMine) }
    }

    /**
     * Applies and persists whether deleted items are shown.
     *
     * @param action Action carrying whether deleted items are shown.
     * @return The [Job] representing this execution.
     */
    private fun showDeleted(action: FiltersAction.ShowDeleted): Job = launch(id = "showDeleted") {
        updateState { it.copy(showDeleted = action.showDeleted) }
        actionBarFile?.save { (it ?: defaults).copy(showDeleted = action.showDeleted) }
    }

    companion object {
        private const val TAG = "FiltersStore"

        /**
         * Gets the key of the filters store persisted to [actionBarFile] among the stores shared by the navigation host.
         *
         * @param actionBarFile File the filters are persisted to.
         * @return The key, unique per file.
         */
        fun key(actionBarFile: ActionBarFile): String = "filters_${actionBarFile.path}"

        /**
         * Creates a filters store over [properties], searching all of them by default.
         *
         * @param properties Map of property keys to their display labels as translation keys.
         * @param actionBarFile File the filters are persisted to.
         * @param sortProperty Key of the property the list is sorted by default.
         * @param sortAscending Whether the list is sorted in ascending order by default.
         * @param showMineToggle Whether the filters offer the toggle showing only the items of the current user.
         * @param showDeletedToggle Whether the filters offer the show deleted toggle.
         * @param visibleProperties Keys of the properties shown by default. Defaults to all of [properties].
         * @return The filters store.
         */
        fun get(
            properties: ImmutableMap<String, String>,
            actionBarFile: ActionBarFile,
            sortProperty: String,
            sortAscending: Boolean,
            showMineToggle: Boolean = false,
            showDeletedToggle: Boolean = true,
            visibleProperties: List<String> = properties.keys.toList(),
        ): FiltersStore {
            val keys = properties.keys.toPersistentList()
            val visible = visibleProperties.toPersistentList()
            return FiltersStore(
                state = FiltersState(
                    properties = properties,
                    searchableProperties = keys,
                    sortAscending = sortAscending,
                    sortProperty = sortProperty,
                    visibleProperties = visible,
                    showMineToggle = showMineToggle,
                    showDeletedToggle = showDeletedToggle,
                ),
                actionBarFile = actionBarFile,
                defaults = ActionBarFile.Data(
                    search = "",
                    searchableProperties = keys,
                    sortAscending = sortAscending,
                    sortProperty = sortProperty,
                    visibleProperties = visible,
                ),
            )
        }
    }
}
