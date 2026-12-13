package com.app.builder.ui.showcase

import kotlin.math.roundToInt
import androidx.compose.foundation.background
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.app.builder.data.theme.CustomTheme
import com.app.builder.data.theme.ThemeCache
import com.app.builder.ui.LocalColorScheme
import com.app.builder.ui.MAXIMUM_SHAPE_RADIUS
import com.app.builder.ui.ShapeRole
import com.app.builder.ui.core.button.Button
import com.app.builder.ui.core.button.ButtonStyle
import com.app.builder.ui.core.image.Icon
import com.app.builder.ui.core.list.LazyColumn
import com.app.builder.ui.core.progress.Slider
import com.app.builder.ui.core.text.Text
import com.app.builder.ui.getTranslation
import com.app.builder.ui.shapePercent
import com.app.builder.ui.shapeRadius

/**
 * Displays every corner shape scale as a filled swatch beside a slider setting its corner radius, below a button restoring every default.
 * Radii are shown as a share of [MAXIMUM_SHAPE_RADIUS], from 0% for square to 100%. Moving a slider replaces the corner radius in the [ThemeCache] as it moves.
 * Each shape shows a button restoring its default, enabled once its corner radius is replaced.
 *
 * @param onThemeChange Invoked with the updated theme whenever a slider is released or a shape is reset.
 */
@Composable
fun ShapesShowcase(onThemeChange: (CustomTheme) -> Unit = {}) {
    val colorScheme = LocalColorScheme.current
    val customTheme by ThemeCache.flow.collectAsStateWithLifecycle()

    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(all = 16.dp),
        verticalArrangement = Arrangement.spacedBy(space = 20.dp)
    ) {
        item {
            Button(
                modifier = Modifier.testTag(tag = "shape_reset_all"),
                style = ButtonStyle.TEXT,
                text = getTranslation(key = "shape_reset_all"),
                onClick = { onThemeChange(ThemeCache.setShapes(radii = emptyMap())) }
            )
        }
        items(items = ShapeRole.entries) { role ->
            val replaced = customTheme.shapes[role.name]
            val radius = replaced ?: role.radius.value
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag(tag = "shape_swatch_${role.name}"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(space = 16.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(size = 72.dp)
                        .background(color = colorScheme.primaryContainer, shape = RoundedCornerShape(size = radius.dp))
                )
                Column(modifier = Modifier.weight(weight = 1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(modifier = Modifier.weight(weight = 1f), text = "${role.text} (${shapePercent(radius = radius)}%)", color = colorScheme.onSurface)
                        Button(
                            modifier = Modifier.testTag(tag = "shape_reset_${role.name}"),
                            style = ButtonStyle.TEXT,
                            enabled = replaced != null,
                            content = { Icon(imageVector = Icons.Default.Refresh, contentDescription = getTranslation(key = "shape_reset")) },
                            onClick = { onThemeChange(ThemeCache.setShape(role = role.name, radius = null)) }
                        )
                    }
                    Slider(
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag(tag = "shape_radius_${role.name}"),
                        value = shapePercent(radius = radius).toFloat(),
                        onValueChange = { ThemeCache.setShape(role = role.name, radius = shapeRadius(percent = it.roundToInt().toFloat())) },
                        valueRange = 0f..100f,
                        steps = 99,
                        onValueChangeFinished = { onThemeChange(ThemeCache.value) }
                    )
                }
            }
        }
    }
}
