package com.app.builder.ui.navigation.scene

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.navigation3.runtime.NavEntry
import androidx.navigation3.scene.SceneStrategyScope
import com.app.builder.test.TestCase
import com.app.builder.ui.LocalSplitScreen
import com.app.builder.ui.core.text.Text

class ListDetailSceneTest: TestCase() {

    /** Verifies that the list and detail metadata each hold one entry. */
    @Test
    fun listAndDetailMetadata() = runUnitTest {
        assertEquals(expected = 1, actual = ListDetailSceneStrategy.list(group = "user").size)
        assertEquals(expected = 1, actual = ListDetailSceneStrategy.detail(group = "user").size)
    }

    /** The entries built by [list] and [detail] for the back stack being calculated, by their name. */
    private val names = mutableMapOf<String, NavEntry<String>>()

    /**
     * Calculates the list and detail scene of a back stack.
     *
     * @param entries The entries of the back stack, from the first to the last.
     * @return The keys of the list and the detail of the scene, or `null` when the back stack gets no such scene.
     */
    private fun calculate(vararg entries: NavEntry<String>): List<String>? {
        val strategy = ListDetailSceneStrategy<String>()
        val scope = SceneStrategyScope<String>()
        return with(receiver = strategy) { scope.calculateScene(entries = entries.toList()) }?.entries?.map { entry -> names.entries.first { it.value === entry }.key }
    }

    /**
     * Builds the entry of a list.
     *
     * @param group The group of the list, also used to name the entry.
     * @return The entry, with the key `<group>List`.
     */
    private fun list(group: String): NavEntry<String> =
        NavEntry(key = "${group}List", metadata = ListDetailSceneStrategy.list(group = group)) {}.also { names["${group}List"] = it }

    /**
     * Builds the entry of a detail.
     *
     * @param group The group of the detail.
     * @param name The name of the entry.
     * @return The entry, with [name] as its key.
     */
    private fun detail(group: String, name: String = "${group}Detail"): NavEntry<String> =
        NavEntry(key = name, metadata = ListDetailSceneStrategy.detail(group = group)) {}.also { names[name] = it }

    /** Verifies that calculating the scene with no entries returns null. */
    @Test
    fun calculateSceneEmpty() = runUnitTest {
        assertNull(actual = calculate())
    }

    /** Verifies that a detail gets no scene when the entry below it is not marked as a list, and that an entry that is not marked gets none above a list. */
    @Test
    fun sceneNeedsBothEntriesMarked() = runUnitTest {
        assertNull(actual = calculate(NavEntry(key = "plain", metadata = emptyMap()) {}, detail(group = "user")))
        assertNull(actual = calculate(list(group = "user"), NavEntry(key = "plain", metadata = emptyMap()) {}))
    }

    /** Verifies that a back stack ending in a list gets no scene, whatever is below it. */
    @Test
    fun listOnTopIsShownAlone() = runUnitTest {
        assertNull(actual = calculate(list(group = "user")))
        assertNull(actual = calculate(list(group = "task"), list(group = "user")))
        assertNull(actual = calculate(list(group = "task"), detail(group = "task"), list(group = "user")))
    }

    /** Verifies that a detail is shown beside the list of its own group, and alone when it was opened from another group. */
    @Test
    fun detailIsPairedWithItsOwnList() = runUnitTest {
        assertEquals(expected = listOf("userList", "userDetail"), actual = calculate(list(group = "user"), detail(group = "user")))
        assertEquals(expected = listOf("userList", "userDetail"), actual = calculate(list(group = "task"), detail(group = "task"), list(group = "user"), detail(group = "user")))
        assertNull(actual = calculate(list(group = "user"), detail(group = "user"), detail(group = "building")))
        assertNull(actual = calculate(list(group = "task"), detail(group = "user")))
    }

    /** Verifies that a detail opened from another detail of its group is shown beside the list of the group. */
    @Test
    fun detailReachesItsListThroughDetailsOfItsGroup() = runUnitTest {
        assertEquals(
            expected = listOf("userList", "accountDetail"),
            actual = calculate(list(group = "user"), detail(group = "user"), detail(group = "user", name = "accountDetail"))
        )
    }

    /** Verifies that calculating the scene with a list and one of its details displays both side by side. */
    @Test
    fun calculateSceneShowsBoth() = runUITest {
        val strategy = ListDetailSceneStrategy<String>()
        val scope = SceneStrategyScope<String>()
        val listEntry = NavEntry(key = "list", metadata = ListDetailSceneStrategy.list(group = "user")) { Text(text = "List content") }
        val detailEntry = NavEntry(key = "detail", metadata = ListDetailSceneStrategy.detail(group = "user")) { Text(text = "Detail content") }
        val scene = with(receiver = strategy) { scope.calculateScene(entries = listOf(listEntry, detailEntry)) }
        assertNotNull(actual = scene)
        assertEquals(expected = listOf(listEntry, detailEntry), actual = scene.entries)
        assertEquals(expected = listOf(element = listEntry), actual = scene.previousEntries)

        setUI {
            CompositionLocalProvider(value = LocalSplitScreen provides true) {
                scene.content()
            }
        }

        onNodeWithText("List content").assertIsDisplayed()
        onNodeWithText("Detail content").assertIsDisplayed()
    }

    /** Verifies that only the detail is displayed when the split screen is disabled. */
    @Test
    fun singleScreenShowsTheDetailOnly() = runUITest {
        val strategy = ListDetailSceneStrategy<String>()
        val scope = SceneStrategyScope<String>()
        val listEntry = NavEntry(key = "list", metadata = ListDetailSceneStrategy.list(group = "user")) { Text(text = "List content") }
        val detailEntry = NavEntry(key = "detail", metadata = ListDetailSceneStrategy.detail(group = "user")) { Text(text = "Detail content") }
        val scene = with(receiver = strategy) { scope.calculateScene(entries = listOf(listEntry, detailEntry)) }
        assertNotNull(actual = scene)
        assertEquals(expected = listOf(listEntry, detailEntry), actual = scene.entries)
        assertEquals(expected = listOf(element = listEntry), actual = scene.previousEntries)

        setUI {
            CompositionLocalProvider(value = LocalSplitScreen provides false) {
                scene.content()
            }
        }

        onAllNodesWithText("List content").assertCountEquals(0)
        onNodeWithText("Detail content").assertIsDisplayed()
    }
}
