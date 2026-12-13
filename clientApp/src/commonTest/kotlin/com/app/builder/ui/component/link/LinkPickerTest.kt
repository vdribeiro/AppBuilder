package com.app.builder.ui.component.link

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.uuid.Uuid
import kotlinx.coroutines.flow.MutableStateFlow
import androidx.compose.foundation.layout.Column
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.app.builder.core.security.uuid
import com.app.builder.data.storage.AppFile
import com.app.builder.data.storage.file.ActionBarFile
import com.app.builder.test.TestCase
import com.app.builder.ui.component.filters.FiltersState
import com.app.builder.ui.component.filters.FiltersStore
import com.app.builder.ui.core.button.Button

class LinkPickerTest: TestCase() {

    /**
     * An entity to pick.
     *
     * @property uuid The unique identifier of the entity.
     * @property name The name of the entity.
     */
    private data class Candidate(val uuid: Uuid = uuid(), val name: String = "")

    /**
     * A row showing a [Candidate].
     *
     * @property uuid The unique identifier of the entity, as text.
     * @property text The name of the entity, followed by a star when it is ticked.
     */
    private data class CandidateRow(val uuid: String, val text: String)

    private val first = Candidate(name = "First")
    private val second = Candidate(name = "Second")

    /**
     * Creates a picker store over [first] and [second], whose rows show their names, ticked ones marked with a star.
     *
     * @return The [LinkPickerStore] instance.
     */
    private fun pickerStore(): LinkPickerStore<Candidate, CandidateRow> = store {
        LinkPickerStore(
            state = LinkPickerState(),
            candidates = MutableStateFlow(value = listOf(first, second)),
            filters = MutableStateFlow(value = ActionBarFile.Data()),
            uuid = { it.uuid },
            toItems = { candidates, _, picked ->
                candidates.map { CandidateRow(uuid = it.uuid.toString(), text = if (it.uuid in picked) "${it.name}*" else it.name) }
            }
        )
    }

    /**
     * Renders the picker of [pickerStore] tagged `picker`, with a button per row tagged `row_` and its index, and a button tagged `row_invalid` clicking a row without a unique identifier, and waits for the entities to reach the store.
     *
     * @param pickerStore The link picker store.
     * @param filtersStore The list filters of the entities.
     * @param onConfirm Callback for when the picker is saved, with the ticked entities.
     */
    private fun ComposeUiTest.setPicker(
        pickerStore: LinkPickerStore<Candidate, CandidateRow>,
        filtersStore: FiltersStore = store { FiltersStore(state = FiltersState()) },
        onConfirm: (List<Candidate>) -> Unit = {},
    ) {
        setUI {
            LinkPicker(
                modifier = Modifier.testTag(tag = "picker"),
                store = pickerStore,
                filtersStore = filtersStore,
                title = "picker_title",
                onConfirm = onConfirm,
            ) { items, onClick ->
                Column {
                    items.forEachIndexed { index, item ->
                        Button(modifier = Modifier.testTag(tag = "row_$index"), text = item.text, onClick = { onClick(item.uuid) })
                    }
                    Button(modifier = Modifier.testTag(tag = "row_invalid"), text = "Invalid", onClick = { onClick("invalid") })
                }
            }
        }
        waitUntil { pickerStore.state.candidates.size == 2 }
    }

    /**
     * Opens the picker of [pickerStore] and waits for it to show.
     *
     * @param pickerStore The link picker store.
     * @param picked The unique identifiers of the entities to tick.
     */
    private fun ComposeUiTest.open(pickerStore: LinkPickerStore<Candidate, CandidateRow>, picked: Set<Uuid> = emptySet()) {
        pickerStore.send(action = LinkPickerAction.Open(picked = picked))
        waitUntil { onAllNodesWithTag(testTag = "picker").fetchSemanticsNodes().isNotEmpty() }
    }

    /** Verifies that nothing is shown while the picker is closed. */
    @Test
    fun hiddenWhileClosed() = runUITest {
        setPicker(pickerStore = pickerStore())

        onNodeWithTag(testTag = "picker").assertDoesNotExist()
        onNodeWithTag(testTag = "row_0").assertDoesNotExist()
        onNodeWithTag(testTag = "action_save").assertDoesNotExist()
    }

    /** Verifies that the open picker shows its title, the save, back and filters buttons and the rows given by the list slot, ticked as it was opened. */
    @Test
    fun openShowsTheRows() = runUITest {
        val picker = pickerStore()
        setPicker(pickerStore = picker)

        open(pickerStore = picker, picked = setOf(element = second.uuid))

        onNodeWithText(text = "picker_title").assertIsDisplayed()
        listOf("action_back", "action_save", "action_expand").forEach { onNodeWithTag(testTag = it).assertIsDisplayed() }
        onNodeWithTag(testTag = "row_0").assertTextEquals("First")
        onNodeWithTag(testTag = "row_1").assertTextEquals("Second*")
        onNodeWithTag(testTag = "row_2").assertDoesNotExist()
    }

    /** Verifies that clicking a row ticks its entity in the store and clicking it again unticks it. */
    @Test
    fun rowClickToggles() = runUITest {
        val picker = pickerStore()
        setPicker(pickerStore = picker)
        open(pickerStore = picker)

        onNodeWithTag(testTag = "row_0").performClick()
        waitUntil { picker.state.picked == setOf(element = first.uuid) }
        onNodeWithTag(testTag = "row_0").assertTextEquals("First*")

        onNodeWithTag(testTag = "row_1").performClick()
        waitUntil { picker.state.picked == setOf(first.uuid, second.uuid) }

        onNodeWithTag(testTag = "row_0").performClick()
        waitUntil { picker.state.picked == setOf(element = second.uuid) }
        onNodeWithTag(testTag = "row_0").assertTextEquals("First")
        onNodeWithTag(testTag = "row_1").assertTextEquals("Second*")
    }

    /** Verifies that a clicked row whose unique identifier is not valid ticks nothing. */
    @Test
    fun rowClickWithoutUuidTicksNothing() = runUITest {
        val picker = pickerStore()
        setPicker(pickerStore = picker)
        open(pickerStore = picker, picked = setOf(element = first.uuid))

        onNodeWithTag(testTag = "row_invalid").performClick()
        waitForIdle()

        assertEquals(expected = setOf(element = first.uuid), actual = picker.state.picked)
        assertTrue(actual = picker.state.open)
    }

    /** Verifies that saving confirms the ticked entities once and closes the picker. */
    @Test
    fun saveConfirmsAndCloses() = runUITest {
        val confirmed = mutableListOf<List<Candidate>>()
        val picker = pickerStore()
        setPicker(pickerStore = picker, onConfirm = { confirmed.add(element = it.toList()) })
        open(pickerStore = picker, picked = setOf(element = first.uuid))

        onNodeWithTag(testTag = "row_1").performClick()
        waitUntil { picker.state.picked.size == 2 }
        onNodeWithTag(testTag = "action_save").performClick()
        waitUntil { !picker.state.open }

        assertEquals(expected = listOf(element = listOf(first, second)), actual = confirmed)
        assertTrue(actual = picker.state.picked.isEmpty())
        waitUntil { onAllNodesWithTag(testTag = "picker").fetchSemanticsNodes().isEmpty() }
    }

    /** Verifies that saving with nothing ticked confirms no entities and closes the picker. */
    @Test
    fun saveWithNothingTicked() = runUITest {
        val confirmed = mutableListOf<List<Candidate>>()
        val picker = pickerStore()
        setPicker(pickerStore = picker, onConfirm = { confirmed.add(element = it.toList()) })
        open(pickerStore = picker)

        onNodeWithTag(testTag = "action_save").performClick()
        waitUntil { !picker.state.open }

        assertEquals(expected = listOf(element = emptyList()), actual = confirmed)
    }

    /** Verifies that the back button closes the picker without confirming the ticked entities. */
    @Test
    fun dismissClosesWithoutConfirming() = runUITest {
        val confirmed = mutableListOf<List<Candidate>>()
        val picker = pickerStore()
        setPicker(pickerStore = picker, onConfirm = { confirmed.add(element = it.toList()) })
        open(pickerStore = picker)

        onNodeWithTag(testTag = "row_0").performClick()
        waitUntil { picker.state.picked.isNotEmpty() }
        onNodeWithTag(testTag = "action_back").performClick()
        waitUntil { !picker.state.open }

        assertEquals(expected = emptyList(), actual = confirmed)
        assertTrue(actual = picker.state.picked.isEmpty())
        waitUntil { onAllNodesWithTag(testTag = "picker").fetchSemanticsNodes().isEmpty() }
    }

    /** Verifies that the filters button of the picker expands the list filters, which show the number of rows and no deleted items toggle, and collapses them. */
    @Test
    fun filtersButtonExpandsTheFilters() = runUITest {
        val picker = pickerStore()
        val filtersStore = store { FiltersStore(state = FiltersState()) }
        setPicker(pickerStore = picker, filtersStore = filtersStore)
        open(pickerStore = picker)

        onNodeWithTag(testTag = "action_search").assertDoesNotExist()
        onNodeWithTag(testTag = "action_count").assertDoesNotExist()

        onNodeWithTag(testTag = "action_expand").performClick()
        waitUntil { filtersStore.state.filtersExpanded }
        onNodeWithTag(testTag = "action_count").assertTextEquals("2")
        onNodeWithTag(testTag = "action_search").assertIsDisplayed()
        onNodeWithTag(testTag = "action_show_deleted").assertDoesNotExist()

        onNodeWithTag(testTag = "action_expand").performClick()
        waitUntil { !filtersStore.state.filtersExpanded }
        onNodeWithTag(testTag = "action_search").assertDoesNotExist()
    }
}
