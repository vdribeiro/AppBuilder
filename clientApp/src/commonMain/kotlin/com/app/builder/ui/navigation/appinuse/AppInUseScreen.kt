package com.app.builder.ui.navigation.appinuse

import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.tooling.preview.PreviewLightDark
import com.app.builder.ui.Preview
import com.app.builder.ui.component.container.AppInUse
import com.app.builder.ui.screen.Screen

/**
 * The screen shown while another running instance of the app owns the database.
 *
 * @param onUseHere Called when the user chooses to use the app in this instance.
 */
@Composable
fun AppInUseScreen(onUseHere: () -> Unit) {
    Screen(contentAlignment = Alignment.Center) {
        AppInUse(onUseHere = onUseHere)
    }
}

@PreviewLightDark
@Composable
private fun AppInUseScreenPreview() = Preview {
    AppInUseScreen(onUseHere = {})
}
