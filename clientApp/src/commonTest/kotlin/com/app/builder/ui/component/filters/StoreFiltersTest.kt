package com.app.builder.ui.component.filters

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.persistentMapOf
import androidx.compose.foundation.layout.Row
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import com.app.builder.test.TestCase

class StoreFiltersTest: TestCase() {

    /** Filters over a title and a state property, both searchable and visible, sorted by title in ascending order, offering the toggle for the items of the current user. */
    private val filters = FiltersState(
        properties = persistentMapOf("TITLE" to "task_title", "STATE" to "task_state"),
        searchableProperties = persistentListOf("TITLE", "STATE"),
        sortAscending = true,
        sortProperty = "TITLE",
        visibleProperties = persistentListOf("TITLE", "STATE"),
        showMineToggle = true,
    )

    /**
     * Creates a filters store kept in memory only.
     *
     * @param state Initial filters state.
     * @return The [FiltersStore] instance.
     */
    private fun filtersStore(state: FiltersState = filters): FiltersStore = store { FiltersStore(state = state) }

    /**
     * Renders the filters of [filtersStore] in a row.
     *
     * @param filtersStore Store holding the list filters.
     * @param showMineToggle Whether to offer the toggle for the items of the current user.
     * @param showDeletedToggle Whether to offer the deleted items toggle.
     * @param count Number of items shown, or `null` to show the count of [filtersStore].
     */
    private fun ComposeUiTest.setFilters(filtersStore: FiltersStore, showMineToggle: Boolean = true, showDeletedToggle: Boolean = true, count: Int? = null) {
        setUI {
            Row {
                StoreFilters(filtersStore = filtersStore, showMineToggle = showMineToggle, showDeletedToggle = showDeletedToggle, count = count)
            }
        }
    }

    /** Verifies that the button expands the collapsed filters and collapses the expanded ones through the store. */
    @Test
    fun buttonExpandsAndCollapses() = runUITest {
        val filtersStore = filtersStore()
        setUI { StoreFiltersButton(filtersStore = filtersStore) }

        onNodeWithTag(testTag = "action_expand").assertIsDisplayed().performClick()
        waitUntil { filtersStore.state.filtersExpanded }

        onNodeWithTag(testTag = "action_expand").performClick()
        waitUntil { !filtersStore.state.filtersExpanded }
    }

    /** Verifies that the count shown is the one of the store when none is given. */
    @Test
    fun countFromStore() = runUITest {
        setFilters(filtersStore = filtersStore(state = filters.copy(count = 12)))
        onNodeWithTag(testTag = "action_count").assertTextEquals("12")
    }

    /** Verifies that a given count is shown in place of the one of the store. */
    @Test
    fun givenCountReplacesTheStoreCount() = runUITest {
        setFilters(filtersStore = filtersStore(state = filters.copy(count = 12)), count = 3)
        onNodeWithTag(testTag = "action_count").assertTextEquals("3")
    }

    /** Verifies that no count is shown while neither the store nor the caller has one. */
    @Test
    fun noCount() = runUITest {
        setFilters(filtersStore = filtersStore())
        onNodeWithTag(testTag = "action_count").assertDoesNotExist()
    }

    /** Verifies that the sort button switches the sort direction in the store. */
    @Test
    fun sortButtonSelectsSortOrder() = runUITest {
        val filtersStore = filtersStore()
        setFilters(filtersStore = filtersStore)

        onNodeWithTag(testTag = "action_sort").performClick()
        waitUntil { !filtersStore.state.sortAscending }

        onNodeWithTag(testTag = "action_sort").performClick()
        waitUntil { filtersStore.state.sortAscending }
    }

    /** Verifies that a property clicked in the sort properties menu becomes the sort property in the store. */
    @Test
    fun sortPropertyMenuSelectsSortProperty() = runUITest {
        val filtersStore = filtersStore()
        setFilters(filtersStore = filtersStore)

        onNodeWithTag(testTag = "action_sort_property").performClick()
        onNodeWithText(text = "task_state").performClick()
        waitUntil { filtersStore.state.sortProperty == "STATE" }
    }

    /** Verifies that a property clicked in the visible properties menu is toggled among the visible properties in the store. */
    @Test
    fun visiblePropertiesMenuTogglesVisibleProperty() = runUITest {
        val filtersStore = filtersStore()
        setFilters(filtersStore = filtersStore)

        onNodeWithTag(testTag = "action_visible_properties").performClick()
        onNodeWithText(text = "task_state").performClick()
        waitUntil { filtersStore.state.visibleProperties == listOf("TITLE") }
    }

    /** Verifies that the toggle for the items of the current user shows only them and then every item again in the store. */
    @Test
    fun showMineToggle() = runUITest {
        val filtersStore = filtersStore()
        setFilters(filtersStore = filtersStore)

        onNodeWithTag(testTag = "action_show_mine").performClick()
        waitUntil { filtersStore.state.showMine }

        onNodeWithTag(testTag = "action_show_mine").performClick()
        waitUntil { !filtersStore.state.showMine }
    }

    /** Verifies that the toggle for the items of the current user is not offered when the caller hides it, while the deleted items toggle stays. */
    @Test
    fun showMineToggleHiddenByCaller() = runUITest {
        setFilters(filtersStore = filtersStore(), showMineToggle = false)

        onNodeWithTag(testTag = "action_show_mine").assertDoesNotExist()
        onNodeWithTag(testTag = "action_show_deleted").assertIsDisplayed()
    }

    /** Verifies that the toggle for the items of the current user is not offered when the filters do not offer it, as by default. */
    @Test
    fun showMineToggleHiddenByFilters() = runUITest {
        setFilters(filtersStore = filtersStore(state = FiltersState()))

        onNodeWithTag(testTag = "action_show_mine").assertDoesNotExist()
        onNodeWithTag(testTag = "action_show_deleted").assertIsDisplayed()
    }

    /** Verifies that the deleted items toggle shows and hides the deleted items in the store. */
    @Test
    fun showDeletedToggle() = runUITest {
        val filtersStore = filtersStore()
        setFilters(filtersStore = filtersStore)

        onNodeWithTag(testTag = "action_show_deleted").performClick()
        waitUntil { filtersStore.state.showDeleted }

        onNodeWithTag(testTag = "action_show_deleted").performClick()
        waitUntil { !filtersStore.state.showDeleted }
    }

    /** Verifies that the deleted items toggle is not offered when the caller hides it, while the other filter buttons stay. */
    @Test
    fun showDeletedToggleHiddenByCaller() = runUITest {
        setFilters(filtersStore = filtersStore(), showDeletedToggle = false)

        onNodeWithTag(testTag = "action_show_deleted").assertDoesNotExist()
        listOf("action_search", "action_sort", "action_sort_property", "action_visible_properties").forEach { onNodeWithTag(testTag = it).assertIsDisplayed() }
    }

    /** Verifies that the deleted items toggle is not offered when the filters do not offer it. */
    @Test
    fun showDeletedToggleHiddenByFilters() = runUITest {
        setFilters(filtersStore = filtersStore(state = filters.copy(showDeletedToggle = false)))

        onNodeWithTag(testTag = "action_show_deleted").assertDoesNotExist()
        onNodeWithTag(testTag = "action_search").assertIsDisplayed()
    }

    /** Verifies that the search button opens the search input, typing sends the search query, and the close button closes the input and clears the query, all through the store. */
    @Test
    fun searchOpensTypesAndCloses() = runUITest {
        val filtersStore = filtersStore()
        setFilters(filtersStore = filtersStore)

        onNodeWithTag(testTag = "action_search_input").assertDoesNotExist()
        onNodeWithTag(testTag = "action_search").performClick()
        waitUntil { filtersStore.state.searchExpanded }
        onNodeWithTag(testTag = "action_sort").assertDoesNotExist()

        onNodeWithTag(testTag = "action_search_input").performTextInput(text = "query")
        waitUntil { filtersStore.state.search == "query" }

        onNodeWithTag(testTag = "action_search_close").performClick()
        waitUntil { !filtersStore.state.searchExpanded && filtersStore.state.search == "" }
        onNodeWithTag(testTag = "action_search").assertIsDisplayed()
    }

    /** Verifies that a property clicked in the searchable properties menu of the open search is toggled among the searchable properties in the store. */
    @Test
    fun searchablePropertiesMenuTogglesSearchableProperty() = runUITest {
        val filtersStore = filtersStore(state = filters.copy(searchExpanded = true))
        setFilters(filtersStore = filtersStore)

        onNodeWithTag(testTag = "action_searchable_properties").performClick()
        onNodeWithText(text = "task_title").performClick()
        waitUntil { filtersStore.state.searchableProperties == listOf("STATE") }

        assertEquals(expected = listOf("TITLE", "STATE"), actual = filtersStore.state.visibleProperties)
    }
}
