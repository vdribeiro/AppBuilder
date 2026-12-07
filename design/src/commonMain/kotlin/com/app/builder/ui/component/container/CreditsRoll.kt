package com.app.builder.ui.component.container

import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.PreviewLightDark
import androidx.compose.ui.unit.dp
import com.app.builder.ui.LocalTypography
import com.app.builder.ui.Preview
import com.app.builder.ui.core.text.Text
import com.app.builder.ui.getTranslation

/**
 * A section of the [CreditsRoll].
 *
 * @property title The translation key of the section's title.
 * @property lines The section's lines, shown as they are.
 */
@Immutable
data class CreditsSection(
    val title: String,
    val lines: ImmutableList<String> = persistentListOf(),
)

/** The distance the credits travel each second. */
private val rollSpeed = 48.dp

/**
 * Credits rolling from the bottom of the screen to the top, once, like the end of a film.
 *
 * @param modifier The [Modifier] to be applied to the root layout.
 * @param title The title shown first, as it is.
 * @param sections The sections rolling after the title.
 * @param onFinished Callback invoked when the last line has left the screen.
 */
@Composable
fun CreditsRoll(
    modifier: Modifier = Modifier,
    title: String = "",
    sections: ImmutableList<CreditsSection> = persistentListOf(),
    onFinished: () -> Unit = {},
) {
    val typography = LocalTypography.current
    val density = LocalDensity.current
    val scrollState = rememberScrollState()

    LaunchedEffect(key1 = scrollState.maxValue) {
        if (scrollState.maxValue == 0 || scrollState.maxValue == Int.MAX_VALUE) return@LaunchedEffect
        val pixelsPerSecond = with(receiver = density) { rollSpeed.toPx() }
        scrollState.scrollTo(value = 0)
        scrollState.animateScrollTo(
            value = scrollState.maxValue,
            animationSpec = tween(durationMillis = (scrollState.maxValue / pixelsPerSecond * 1000).toInt(), easing = LinearEasing),
        )
        onFinished()
    }

    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val height = maxHeight
        Column(
            modifier = Modifier
                .testTag(tag = "credits_roll")
                .fillMaxSize()
                .verticalScroll(state = scrollState, enabled = false),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(space = 32.dp),
        ) {
            Spacer(modifier = Modifier.height(height = height))
            Text(text = title, textAlign = TextAlign.Center, style = typography.headlineMedium)
            sections.forEach { section ->
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(space = 4.dp),
                ) {
                    Text(text = getTranslation(key = section.title), textAlign = TextAlign.Center, style = typography.titleMedium)
                    section.lines.forEach { line ->
                        Text(text = line, textAlign = TextAlign.Center, style = typography.bodyLarge)
                    }
                }
            }
            Spacer(modifier = Modifier.height(height = height))
        }
    }
}

@PreviewLightDark
@Composable
private fun CreditsRollPreview() = Preview {
    CreditsRoll(
        title = "App",
        sections = persistentListOf(
            CreditsSection(title = "Built with", lines = persistentListOf("Kotlin", "Compose")),
        ),
    )
}
