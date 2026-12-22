package com.app.builder.ui.core.text

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Search
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.material3.ExpandedDockedSearchBar
import androidx.compose.material3.ExpandedFullScreenSearchBar
import androidx.compose.material3.SearchBarDefaults
import androidx.compose.material3.rememberSearchBarState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.launch
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.PreviewLightDark
import androidx.compose.ui.unit.dp
import com.app.builder.ui.Preview
import com.app.builder.ui.core.image.Icon
import androidx.compose.material3.SearchBar as MaterialSearchBar

/**
 * A search field that expands to reveal search results when focused, and collapses when a search is submitted.
 *
 * @param modifier The [Modifier] to be applied to the collapsed search bar's layout.
 * @param state The text of the search field.
 * @param onSearch Callback invoked with the text when the user submits a search.
 * @param placeholder An optional composable slot shown when the text is empty.
 * @param fullScreen When `true`, expanding takes over the entire screen instead of showing a bounded panel below the input field. Defaults to `false`.
 * @param results A composable slot rendering the search results shown while expanded.
 */
@Composable
fun SearchBar(
    modifier: Modifier = Modifier,
    state: TextFieldState = rememberTextFieldState(),
    onSearch: (String) -> Unit = {},
    placeholder: (@Composable () -> Unit)? = null,
    fullScreen: Boolean = false,
    results: @Composable ColumnScope.() -> Unit = {},
) {
    val searchBarState = rememberSearchBarState()
    val scope = rememberCoroutineScope()
    val inputField: @Composable () -> Unit = {
        SearchBarDefaults.InputField(
            modifier = Modifier.fillMaxWidth(),
            textFieldState = state,
            searchBarState = searchBarState,
            onSearch = { text ->
                onSearch(text)
                scope.launch { searchBarState.animateToCollapsed() }
            },
            placeholder = placeholder,
            leadingIcon = { Icon(imageVector = Icons.Default.Search) }
        )
    }

    MaterialSearchBar(
        modifier = modifier,
        state = searchBarState,
        inputField = inputField
    )
    when {
        fullScreen -> ExpandedFullScreenSearchBar(
            state = searchBarState,
            inputField = inputField,
            content = results
        )

        else -> ExpandedDockedSearchBar(
            state = searchBarState,
            inputField = inputField,
            content = results
        )
    }
}

@PreviewLightDark
@Composable
private fun SearchBarPreview() = Preview {
    val state = rememberTextFieldState()
    val allItems = listOf("Apple", "Banana", "Cherry", "Date", "Elderberry")

    SearchBar(
        modifier = Modifier.fillMaxWidth(),
        state = state,
        placeholder = { Text(text = "Search fruit") },
        fullScreen = false,
        results = {
            Column {
                allItems.filter { it.contains(other = state.text, ignoreCase = true) }.forEach { item ->
                    Text(text = item, modifier = Modifier.fillMaxWidth().padding(all = 12.dp))
                }
            }
        }
    )
}

@PreviewLightDark
@Composable
private fun SearchBarFullScreenPreview() = Preview {
    val state = rememberTextFieldState()
    val allItems = listOf("Apple", "Banana", "Cherry", "Date", "Elderberry")

    SearchBar(
        modifier = Modifier.fillMaxWidth(),
        state = state,
        placeholder = { Text(text = "Search fruit") },
        fullScreen = true,
        results = {
            Column {
                allItems.filter { it.contains(other = state.text, ignoreCase = true) }.forEach { item ->
                    Text(text = item, modifier = Modifier.fillMaxWidth().padding(all = 12.dp))
                }
            }
        }
    )
}
