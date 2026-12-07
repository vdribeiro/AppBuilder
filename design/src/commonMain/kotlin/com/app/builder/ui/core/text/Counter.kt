package com.app.builder.ui.core.text

import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LocalMinimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.PreviewLightDark
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.isSpecified
import com.app.builder.ui.LocalTypography
import com.app.builder.ui.Preview

/**
 * Shows [count] in a frame with the size, shape and border of an outlined icon button, widening for numbers that do not fit.
 * Like the buttons, it keeps the margin a minimum touch target leaves around the frame, at any width, and the frame carries the number as its own text.
 *
 * @param modifier The [Modifier] to be applied to the frame.
 * @param count The number to show.
 */
@Composable
fun Counter(modifier: Modifier = Modifier, count: Int) {
    val size = IconButtonDefaults.smallContainerSize()
    val minimumSize = LocalMinimumInteractiveComponentSize.current
    val margin = if (minimumSize.isSpecified) ((minimumSize - size.height) / 2).coerceAtLeast(minimumValue = 0.dp) else 0.dp
    Box(
        modifier = modifier
            .semantics(mergeDescendants = true) {}
            .padding(all = margin)
            .defaultMinSize(minWidth = size.width, minHeight = size.height)
            .border(border = IconButtonDefaults.outlinedIconButtonBorder(enabled = true), shape = IconButtonDefaults.outlinedShape)
            .padding(horizontal = 8.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(text = count.toString(), maxLines = 1, style = LocalTypography.current.labelLarge)
    }
}

@PreviewLightDark
@Composable
private fun CounterPreview() = Preview {
    Row {
        Counter(count = 7)
        Counter(count = 12345)
    }
}
