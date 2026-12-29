package com.app.builder.ui.component.container

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.PreviewLightDark
import androidx.compose.ui.unit.dp
import com.app.builder.ui.InjectTranslations
import com.app.builder.ui.LocalTypography
import com.app.builder.ui.Preview
import com.app.builder.ui.core.button.Button
import com.app.builder.ui.core.button.ButtonStyle
import com.app.builder.ui.core.image.Icon
import com.app.builder.ui.core.text.Text
import com.app.builder.ui.getTranslation

/**
 * Tells that the app has to be updated before it can be used, with a button to update it.
 *
 * @param modifier The [Modifier] to be applied to the root layout.
 * @param text The text of the button.
 * @param onClick Called when the user chooses to update the app, or `null` to hide the button.
 */
@Composable
fun UpdateRequired(
    modifier: Modifier = Modifier,
    text: String = "",
    onClick: (() -> Unit)? = null,
) {
    val typography = LocalTypography.current

    Column(
        modifier = modifier.padding(all = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(space = 16.dp),
    ) {
        Icon(modifier = Modifier.size(size = 48.dp), imageVector = Icons.Default.SystemUpdate)
        Text(
            text = getTranslation(key = "update_required_title"),
            style = typography.titleLarge,
            textAlign = TextAlign.Center,
        )
        Text(
            text = getTranslation(key = "update_required_description"),
            style = typography.bodyMedium,
            textAlign = TextAlign.Center,
        )
        if (onClick != null) Button(
            modifier = Modifier.testTag(tag = "update_required_button"),
            style = ButtonStyle.FILLED,
            text = text,
            onClick = { onClick() },
        )
    }
}

@PreviewLightDark
@Composable
private fun UpdateRequiredPreview() = Preview {
    InjectTranslations(
        translations = mapOf(
            "update_required_title" to "Update required",
            "update_required_description" to "This version of the app is no longer supported. Update it to keep using it."
        )
    )
    UpdateRequired(text = "Update", onClick = {})
}
