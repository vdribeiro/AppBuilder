package com.app.builder.ui.component.container

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Devices
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.PreviewLightDark
import androidx.compose.ui.unit.dp
import com.app.builder.ui.LocalTypography
import com.app.builder.ui.Preview
import com.app.builder.ui.core.button.Button
import com.app.builder.ui.core.button.ButtonStyle
import com.app.builder.ui.core.image.Icon
import com.app.builder.ui.core.text.Text
import com.app.builder.ui.getTranslation

/**
 * Tells that the app is already open elsewhere on this device, with a button to use it here instead.
 *
 * @param modifier The [Modifier] to be applied to the root layout.
 * @param onUseHere Called when the user chooses to use the app here.
 */
@Composable
fun AppInUse(
    modifier: Modifier = Modifier,
    onUseHere: () -> Unit = {},
) {
    val typography = LocalTypography.current

    Column(
        modifier = modifier.padding(all = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(space = 16.dp),
    ) {
        Icon(modifier = Modifier.size(size = 48.dp), imageVector = Icons.Default.Devices)
        Text(
            text = getTranslation(key = "app_in_use_title", default = "The app is already open on this device"),
            style = typography.titleLarge,
            textAlign = TextAlign.Center,
        )
        Text(
            text = getTranslation(key = "app_in_use_description", default = "It can only be used in one place at a time. Using it here closes it in the other one."),
            style = typography.bodyMedium,
            textAlign = TextAlign.Center,
        )
        Button(
            modifier = Modifier.testTag(tag = "app_in_use_use_here"),
            style = ButtonStyle.FILLED,
            text = getTranslation(key = "app_in_use_use_here", default = "Use here"),
            onClick = { onUseHere() },
        )
    }
}

@PreviewLightDark
@Composable
private fun AppInUsePreview() = Preview {
    AppInUse()
}
