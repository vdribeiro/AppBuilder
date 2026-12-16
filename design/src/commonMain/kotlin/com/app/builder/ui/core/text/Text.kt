package com.app.builder.ui.core.text

import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.LocalTextStyle
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.PreviewLightDark
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.app.builder.ui.LocalColorScheme
import com.app.builder.ui.Preview
import androidx.compose.material3.Text as MaterialText

/**
 * A standard layout text element that accepts a standard [String], shown as given.
 * Text that does not fit is cut by [overflow], or, with [marquee], kept on one line that scrolls to its end and back.
 *
 * @param modifier The [Modifier] to be applied to the text bounding box layout structure.
 * @param text The literal text string content to render on screen.
 * @param textAlign The alignment strategy for the text within its layout boundaries.
 * @param maxLines The maximum vertical lines allowed before truncating content layout blocks. Ignored with [marquee], which keeps one line.
 * @param style Typography styling configurations applied to the text. Defaults to [LocalTextStyle].
 * @param color The specific color applied to the text layer. Defaults to [Color.Unspecified].
 * @param fontWeight The stroke thickness rendering weight applied to the font glyphs.
 * @param overflow How text that does not fit is cut: [TextOverflow.Ellipsis] at the end, [TextOverflow.StartEllipsis] or [TextOverflow.MiddleEllipsis] on a single line, or [TextOverflow.Clip]. Ignored with [marquee].
 * @param marquee Whether the text stays on one line that, when it does not fit, scrolls to its end and back to its start, pausing at each.
 * @param selectable Whether the text can be selected and copied.
 */
@Composable
fun Text(
    modifier: Modifier = Modifier,
    text: String = "",
    textAlign: TextAlign? = null,
    maxLines: Int = Int.MAX_VALUE,
    style: TextStyle = LocalTextStyle.current,
    color: Color = Color.Unspecified,
    fontWeight: FontWeight? = null,
    overflow: TextOverflow = TextOverflow.Ellipsis,
    marquee: Boolean = false,
    selectable: Boolean = false,
) {
    val content = @Composable {
        MaterialText(
            modifier = if (marquee) modifier.backAndForthScroll() else modifier,
            text = text,
            textAlign = textAlign,
            maxLines = if (marquee) 1 else maxLines,
            softWrap = !marquee,
            style = style,
            color = color,
            fontWeight = fontWeight,
            overflow = if (marquee) TextOverflow.Clip else overflow
        )
    }
    if (selectable) SelectionContainer(content = content) else content()
}

/**
 * A styled layout text element that accepts an [AnnotatedString], enabling rich textual content structures with multi-style spans, embedded inline modifications and hyperlinks.
 *
 * @param modifier The [Modifier] to be applied to the text bounding box layout structure.
 * @param text The rich text buffer container with compiled style span metadata. If null, displays an empty block.
 * @param textAlign The alignment strategy for the text within its layout boundaries.
 * @param maxLines The maximum vertical lines allowed before truncating content layout blocks. Ignored with [marquee], which keeps one line.
 * @param style Typography styling configurations applied to the text. Defaults to [LocalTextStyle].
 * @param color The specific color applied to the text layer. Defaults to [Color.Unspecified].
 * @param fontWeight The stroke thickness rendering weight applied to the font glyphs.
 * @param overflow How text that does not fit is cut: [TextOverflow.Ellipsis] at the end, [TextOverflow.StartEllipsis] or [TextOverflow.MiddleEllipsis] on a single line, or [TextOverflow.Clip]. Ignored with [marquee].
 * @param marquee Whether the text stays on one line that, when it does not fit, scrolls to its end and back to its start, pausing at each.
 */
@Composable
fun Text(
    modifier: Modifier = Modifier,
    text: AnnotatedString? = null,
    textAlign: TextAlign? = null,
    maxLines: Int = Int.MAX_VALUE,
    style: TextStyle = LocalTextStyle.current,
    color: Color = Color.Unspecified,
    fontWeight: FontWeight? = null,
    overflow: TextOverflow = TextOverflow.Ellipsis,
    marquee: Boolean = false,
) {
    MaterialText(
        modifier = if (marquee) modifier.backAndForthScroll() else modifier,
        text = text ?: AnnotatedString(text = ""),
        textAlign = textAlign,
        maxLines = if (marquee) 1 else maxLines,
        softWrap = !marquee,
        style = style,
        color = color,
        fontWeight = fontWeight,
        overflow = if (marquee) TextOverflow.Clip else overflow,
    )
}

/** The speed of [backAndForthScroll]. */
private val SCROLL_VELOCITY: Dp = 30.dp

/** The pause of [backAndForthScroll] at each end of the text, in milliseconds. */
private const val SCROLL_PAUSE_MILLIS = 1_500L

/** The times [backAndForthScroll] goes to the end of the text and back before staying at its start. */
private const val SCROLL_ROUNDS = 5

/**
 * Scrolls content wider than its bounds to its end and back to its start, pausing at each, [SCROLL_ROUNDS] times, then leaves it at its start.
 * Content that fits does not move.
 *
 * @receiver The modifier the scroll is added to.
 * @return The modifier with the scroll.
 */
@Composable
private fun Modifier.backAndForthScroll(): Modifier {
    val scrollState = rememberScrollState()
    val density = LocalDensity.current
    LaunchedEffect(key1 = scrollState) {
        snapshotFlow { scrollState.maxValue }.collectLatest { maxValue ->
            if (maxValue <= 0 || maxValue == Int.MAX_VALUE) return@collectLatest
            val durationMillis = (maxValue / with(density) { SCROLL_VELOCITY.toPx() } * 1_000).toInt()
            repeat(times = SCROLL_ROUNDS) {
                delay(timeMillis = SCROLL_PAUSE_MILLIS)
                scrollState.animateScrollTo(value = maxValue, animationSpec = tween(durationMillis = durationMillis, easing = LinearEasing))
                delay(timeMillis = SCROLL_PAUSE_MILLIS)
                scrollState.animateScrollTo(value = 0, animationSpec = tween(durationMillis = durationMillis, easing = LinearEasing))
            }
        }
    }
    return horizontalScroll(state = scrollState, enabled = false)
}

@PreviewLightDark
@Composable
private fun TextPreview() = Preview {
    Column(verticalArrangement = Arrangement.spacedBy(space = 8.dp)) {
        val colorScheme = LocalColorScheme.current
        Text(text = "Text")
        Text(text = AnnotatedString(text = "Text"))
        Text(
            text = "Text",
            textAlign = TextAlign.End
        )
        Text(
            text = "Text",
            maxLines = 1,
            color = colorScheme.primary
        )
        Text(
            text = "Text",
            fontWeight = FontWeight.Bold
        )
        Text(
            text = "Text",
            selectable = true
        )
        Text(
            modifier = Modifier.width(width = 120.dp),
            text = "A long text that does not fit in one line",
            maxLines = 1,
            overflow = TextOverflow.MiddleEllipsis
        )
        Text(
            modifier = Modifier.width(width = 120.dp),
            text = "A long text that does not fit in one line",
            marquee = true
        )
    }
}
