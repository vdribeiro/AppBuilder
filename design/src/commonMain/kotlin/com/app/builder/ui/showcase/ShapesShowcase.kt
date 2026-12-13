package com.app.builder.ui.showcase

import kotlin.math.roundToInt
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.app.builder.data.theme.CustomTheme
import com.app.builder.data.theme.ThemeCache
import com.app.builder.ui.LocalColorScheme
import com.app.builder.ui.ShapeRole
import com.app.builder.ui.component.overlay.ShapePickerDialog
import com.app.builder.ui.core.list.LazyColumn
import com.app.builder.ui.core.progress.Slider
import com.app.builder.ui.core.text.Text

/**
 * Displays every corner shape scale as a labeled list of filled swatches, below a slider that scales every shape's default corner radius at once.
 * Moving the slider replaces every corner radius in the [ThemeCache] as it moves, and back to the defaults at a scale of 1.
 * Clicking a swatch opens a [ShapePickerDialog] that replaces the shape's corner radius in the [ThemeCache].
 *
 * @param onThemeChange Invoked with the updated theme whenever a corner radius is applied or reset, and when the slider is released.
 */
@Composable
fun ShapesShowcase(onThemeChange: (CustomTheme) -> Unit = {}) {
    val colorScheme = LocalColorScheme.current
    val customTheme by ThemeCache.flow.collectAsStateWithLifecycle()
    var editing by remember { mutableStateOf<ShapeRole?>(value = null) }
    var scale by remember { mutableFloatStateOf(value = (customTheme.shapes[ShapeRole.MEDIUM.name] ?: ShapeRole.MEDIUM.radius.value) / ShapeRole.MEDIUM.radius.value) }

    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(all = 16.dp),
        verticalArrangement = Arrangement.spacedBy(space = 20.dp)
    ) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(space = 4.dp)) {
                Text(text = "All shapes (${(scale * 100).roundToInt()}%)", color = colorScheme.onSurface)
                Slider(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag(tag = "shape_scale"),
                    value = scale,
                    onValueChange = {
                        scale = it
                        ThemeCache.setShapes(radii = scaledRadii(scale = it))
                    },
                    valueRange = 0f..MAXIMUM_SCALE,
                    steps = SCALE_STEPS,
                    onValueChangeFinished = { onThemeChange(ThemeCache.value) }
                )
            }
        }
        items(items = ShapeRole.entries) { role ->
            val radius = customTheme.shapes[role.name]?.dp ?: role.radius
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { editing = role }
                    .testTag(tag = "shape_swatch_${role.name}"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(space = 16.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(size = 72.dp)
                        .background(color = colorScheme.primaryContainer, shape = RoundedCornerShape(size = radius))
                )
                Text(text = "${role.text} (${radius.value.roundToInt()}dp)", color = colorScheme.onSurface)
            }
        }
    }

    editing?.let { role ->
        ShapePickerDialog(
            title = role.text,
            radius = customTheme.shapes[role.name]?.dp ?: role.radius,
            onConfirm = { radius ->
                editing = null
                onThemeChange(ThemeCache.setShape(role = role.name, radius = radius.value))
            },
            onReset = {
                editing = null
                onThemeChange(ThemeCache.setShape(role = role.name, radius = null))
            },
            onDismiss = { editing = null }
        )
    }
}

/** The largest scale of the default corner radii the slider reaches. */
private const val MAXIMUM_SCALE = 2f

/** The stops between the ends of the slider, one every tenth of a scale. */
private const val SCALE_STEPS = 19

/**
 * Scales the default corner radius of every shape.
 *
 * @param scale The factor applied to each default radius.
 * @return The scaled radii in dp keyed by shape role name, or none at a scale of 1, which leaves every shape at its default.
 */
private fun scaledRadii(scale: Float): Map<String, Float> =
    if ((scale * 10).roundToInt() == 10) emptyMap() else ShapeRole.entries.associate { it.name to (it.radius.value * scale).roundToInt().toFloat() }
