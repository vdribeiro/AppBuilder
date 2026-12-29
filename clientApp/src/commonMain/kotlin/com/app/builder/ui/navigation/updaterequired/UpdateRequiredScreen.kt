package com.app.builder.ui.navigation.updaterequired

import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.tooling.preview.PreviewLightDark
import com.app.builder.ui.InjectTranslations
import com.app.builder.ui.LocalReloadApp
import com.app.builder.ui.Preview
import com.app.builder.ui.component.container.UpdateRequired
import com.app.builder.ui.getTranslation
import com.app.builder.ui.screen.Screen
import com.app.builder.ui.uri.open

/**
 * The screen shown while the server refuses this app version. Its button reloads the app or opens the update link, and is hidden when neither is possible.
 *
 * @param link The address the app is updated from, or `null` when there is none.
 */
@Composable
fun UpdateRequiredScreen(link: String?) {
    val reload = LocalReloadApp.current
    val uriHandler = LocalUriHandler.current
    val onClick: (() -> Unit)? = when {
        reload != null -> reload
        link != null -> {
            { uriHandler.open(uri = link) }
        }

        else -> null
    }

    Screen(contentAlignment = Alignment.Center) {
        UpdateRequired(
            text = getTranslation(key = if (reload != null) "update_required_reload" else "update_required_update"),
            onClick = onClick
        )
    }
}

@PreviewLightDark
@Composable
private fun UpdateRequiredScreenPreview() = Preview {
    InjectTranslations(
        translations = mapOf(
            "update_required_title" to "Update required",
            "update_required_description" to "This version of the app is no longer supported. Update it to keep using it.",
            "update_required_update" to "Update"
        )
    )
    UpdateRequiredScreen(link = "https://example.com")
}
