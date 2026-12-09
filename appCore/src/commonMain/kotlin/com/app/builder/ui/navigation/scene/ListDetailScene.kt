package com.app.builder.ui.navigation.scene

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.tooling.preview.PreviewLightDark
import androidx.navigation3.runtime.NavEntry
import androidx.navigation3.runtime.NavMetadataKey
import androidx.navigation3.runtime.get
import androidx.navigation3.runtime.metadata
import androidx.navigation3.scene.Scene
import androidx.navigation3.scene.SceneStrategy
import androidx.navigation3.scene.SceneStrategyScope
import com.app.builder.core.config.ClientConfigs
import com.app.builder.ui.LocalSplitScreen
import com.app.builder.ui.Preview
import com.app.builder.ui.core.text.Text
import com.app.builder.ui.screen.LocalScaffold
import com.app.builder.ui.screen.ScaffoldState
import com.app.builder.ui.screen.Skeleton

/**
 * A [SceneStrategy] that returns a [ListDetailScene], showing a list beside one of its details.
 * The last entry has to be a detail, and its list is the nearest list of the same group below it, reached through details of that group only.
 * Any other back stack gets no such scene, such as one ending in a list, or in a detail opened from another group.
 */
class ListDetailSceneStrategy<T: Any>: SceneStrategy<T> {

    override fun SceneStrategyScope<T>.calculateScene(entries: List<NavEntry<T>>): Scene<T>? {
        val detailEntry = entries.lastOrNull() ?: return null
        val detail = detailEntry.metadata[PaneKey] ?: return null
        if (detail.list) return null
        val listEntry = entries.dropLast(n = 1)
            .takeLastWhile { it.metadata[PaneKey]?.group == detail.group }
            .lastOrNull { it.metadata[PaneKey]?.list == true }
            ?: return null

        return ListDetailScene(
            key = listEntry.contentKey,
            previousEntries = entries.dropLast(n = 1),
            listEntry = listEntry,
            detailEntry = detailEntry,
        )
    }

    /** A [Scene] that displays a list and one of its details side-by-side. */
    private data class ListDetailScene<T: Any>(
        override val key: Any,
        override val previousEntries: List<NavEntry<T>>,
        private val listEntry: NavEntry<T>,
        private val detailEntry: NavEntry<T>,
    ): Scene<T> {
        override val entries: List<NavEntry<T>> = listOf(listEntry, detailEntry)
        override val content: @Composable (() -> Unit) = {
            ListDetailContent(
                listContent = { listEntry.Content() },
                detailContent = { detailEntry.Content() },
            )
        }
    }

    /**
     * What an entry is in a [ListDetailScene].
     *
     * @property group The name shared by a list and its details.
     * @property list Whether the entry is the list of the group, as opposed to one of its details.
     */
    private data class Pane(val group: String, val list: Boolean)

    companion object {
        /**
         * Mark this entry as the list of a group, displayed beside a detail of the group.
         *
         * @param group The name shared by the list and its details.
         * @return The metadata map to attach to the entry.
         */
        fun list(group: String): Map<String, Any> = metadata { put(key = PaneKey, value = Pane(group = group, list = true)) }

        /**
         * Mark this entry as a detail of a group, displayed beside the list of the group.
         *
         * @param group The name shared by the list and its details.
         * @return The metadata map to attach to the entry.
         */
        fun detail(group: String): Map<String, Any> = metadata { put(key = PaneKey, value = Pane(group = group, list = false)) }
    }

    /** Metadata key holding what a [NavEntry] is in a [ListDetailScene]. */
    private object PaneKey: NavMetadataKey<Pane>
}

/**
 * Renders a responsive layout that toggles between a split-screen view and a single view based on the [LocalSplitScreen] state.
 * In split-screen mode, both entries are displayed side-by-side in a [Row], sharing the available space according to the defined ratio in [ClientConfigs.splitPaneRatio].
 * In single-screen mode, only the [detailContent] is displayed.
 *
 * @param listContent The composable content of the list, shown at the start.
 * @param detailContent The composable content of the detail, shown at the end.
 */
@Composable
private fun ListDetailContent(
    listContent: @Composable () -> Unit,
    detailContent: @Composable () -> Unit,
) {
    if (!LocalSplitScreen.current) {
        detailContent()
        return
    }

    var scaffoldState by remember { mutableStateOf(value = ScaffoldState()) }
    val configs by ClientConfigs.flow.collectAsState()
    val safeRatio = (configs.splitPaneRatio / 100f).coerceIn(minimumValue = 0.01f, maximumValue = 0.99f)
    Skeleton(
        onBackClick = scaffoldState.onBackClick,
        topBar = scaffoldState.topBar,
        bottomBar = scaffoldState.bottomBar,
        snackbarHost = scaffoldState.snackbarHost,
    ) {
        Row(modifier = Modifier.fillMaxSize()) {
            Box(modifier = Modifier.weight(weight = 1f - safeRatio)) {
                CompositionLocalProvider(value = LocalScaffold provides {}) {
                    listContent()
                }
            }
            Box(modifier = Modifier.weight(weight = safeRatio)) {
                CompositionLocalProvider(value = LocalScaffold provides { scaffoldState = it }) {
                    detailContent()
                }
            }
        }
    }
}

@PreviewLightDark
@Composable
private fun ListDetailContentBothPreview() = Preview {
    CompositionLocalProvider(value = LocalSplitScreen provides true) {
        ListDetailContent(
            listContent = {
                Box(
                    modifier = Modifier.fillMaxSize().background(Color.LightGray),
                    contentAlignment = Alignment.Center
                ) {
                    Text(text = "List")
                }
            },
            detailContent = {
                Box(
                    modifier = Modifier.fillMaxSize().background(Color.Gray),
                    contentAlignment = Alignment.Center
                ) {
                    Text(text = "Detail")
                }
            }
        )
    }
}

@PreviewLightDark
@Composable
private fun ListDetailContentDetailOnlyPreview() = Preview {
    CompositionLocalProvider(value = LocalSplitScreen provides false) {
        ListDetailContent(
            listContent = {
                Box(
                    modifier = Modifier.fillMaxSize().background(Color.LightGray),
                    contentAlignment = Alignment.Center
                ) {
                    Text(text = "List")
                }
            },
            detailContent = {
                Box(
                    modifier = Modifier.fillMaxSize().background(Color.Gray),
                    contentAlignment = Alignment.Center
                ) {
                    Text(text = "Detail")
                }
            }
        )
    }
}
