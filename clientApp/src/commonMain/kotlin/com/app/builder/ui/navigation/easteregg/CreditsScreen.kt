package com.app.builder.ui.navigation.easteregg

import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import androidx.compose.runtime.Composable
import androidx.compose.ui.tooling.preview.PreviewLightDark
import com.app.builder.AppInfo
import com.app.builder.ui.Preview
import com.app.builder.ui.component.bar.TopActionBar
import com.app.builder.ui.component.container.CreditsRoll
import com.app.builder.ui.component.container.CreditsSection
import com.app.builder.ui.navigation.LocalRouter
import com.app.builder.ui.screen.Screen

/** The sections of the credits, each a translation key of its title with its lines. */
private val sections: ImmutableList<CreditsSection> = persistentListOf(
    CreditsSection(title = "credits_created_by", lines = persistentListOf("Vitor Ribeiro")),
    CreditsSection(title = "credits_built_with", lines = persistentListOf("Kotlin & Compose Multiplatform")),
    CreditsSection(title = "credits_platforms", lines = persistentListOf("Android", "iOS", "Desktop", "Web")),
    CreditsSection(title = "credits_thanks"),
)

/** The Credits Screen, rolling the app's credits once and returning to the previous screen when they end. */
@Composable
fun CreditsScreen() {
    val router = LocalRouter.current

    Screen(
        onBackClick = { router.back() },
        topBar = {
            TopActionBar(
                title = "credits_title",
                onBackClick = { router.back() }
            )
        },
    ) {
        CreditsRoll(
            title = AppInfo.NAME,
            sections = sections,
            onFinished = { router.back() },
        )
    }
}

@PreviewLightDark
@Composable
private fun CreditsScreenPreview() = Preview {
    CreditsScreen()
}
