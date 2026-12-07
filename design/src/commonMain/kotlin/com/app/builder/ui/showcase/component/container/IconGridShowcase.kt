package com.app.builder.ui.showcase.component.container

import kotlinx.collections.immutable.persistentListOf
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.TouchApp
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.app.builder.ui.component.container.IconGrid
import com.app.builder.ui.component.container.IconGridCell
import com.app.builder.ui.core.text.Text
import com.app.builder.ui.showcase.ShowcaseSection

/** Displays the icon grid component. */
@Composable
fun IconGridShowcase() {
    Column(
        modifier = Modifier.padding(all = 16.dp),
        verticalArrangement = Arrangement.spacedBy(space = 32.dp),
    ) {
        ShowcaseSection(title = "Icon Grid") { IconGridPreview() }
    }
}

@Composable
private fun IconGridPreview() {
    var clicked by remember { mutableStateOf(value = "none") }
    Column(verticalArrangement = Arrangement.spacedBy(space = 16.dp)) {
        Text(text = "Clicked: $clicked")
        IconGrid(
            cells = persistentListOf(
                IconGridCell(name = "Credits", icon = Icons.Default.Movie),
                IconGridCell(name = "Stacker", icon = Icons.Default.Layers),
                IconGridCell(name = "Clicker", icon = Icons.Default.TouchApp),
                IconGridCell(name = "Mayhem", icon = Icons.Default.Build),
            ),
            onCellClick = { clicked = it },
        )
    }
}
