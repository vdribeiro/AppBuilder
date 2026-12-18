package com.app.builder.ui.navigation.splash

import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.tooling.preview.PreviewLightDark
import androidx.compose.ui.unit.dp
import com.app.builder.data.resource.ImageResource
import com.app.builder.ui.Preview
import com.app.builder.ui.component.image.toImage
import com.app.builder.ui.core.image.Image
import com.app.builder.ui.screen.Screen

/** The Splash Screen. */
@Composable
fun SplashScreen(
) {
    val logo = remember { ImageResource.Launcher.toImage() }
    Screen(contentAlignment = Alignment.Center) {
        Image(
            modifier = Modifier
                .testTag(tag = "splash_logo")
                .size(size = 96.dp),
            image = logo,
            contentScale = ContentScale.Fit,
        )
    }
}

@PreviewLightDark
@Composable
private fun SplashScreenPreview() = Preview {
    SplashScreen()
}
