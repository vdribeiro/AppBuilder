package com.app.builder.ui.component.container

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Lock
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
import com.app.builder.ui.core.image.Icon
import com.app.builder.ui.core.text.Text
import com.app.builder.ui.getTranslation

/**
 * Tells that the account no longer has access to what a screen shows.
 *
 * @param modifier The [Modifier] to be applied to the root layout.
 * @param name The translation key of the name of what the account cannot access.
 */
@Composable
fun NoAccess(
    modifier: Modifier = Modifier,
    name: String,
) {
    val typography = LocalTypography.current

    Column(
        modifier = modifier
            .testTag(tag = "no_access")
            .padding(all = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(space = 16.dp),
    ) {
        Icon(modifier = Modifier.size(size = 48.dp), imageVector = Icons.Default.Lock)
        Text(
            text = getTranslation(key = "no_access_title", default = "No access"),
            style = typography.titleLarge,
            textAlign = TextAlign.Center,
        )
        Text(
            text = getTranslation(key = "no_access_description", default = "You no longer have access to %1\$s.", getTranslation(key = name)),
            style = typography.bodyMedium,
            textAlign = TextAlign.Center,
        )
    }
}

@PreviewLightDark
@Composable
private fun NoAccessPreview() = Preview {
    InjectTranslations(
        translations = mapOf(
            "no_access_title" to "No access",
            "no_access_description" to "You no longer have access to %1\$s.",
            "permission_building" to "Buildings",
        )
    )
    NoAccess(name = "permission_building")
}
