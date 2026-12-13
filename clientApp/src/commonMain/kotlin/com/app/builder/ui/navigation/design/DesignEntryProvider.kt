package com.app.builder.ui.navigation.design

import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation3.runtime.EntryProviderScope
import androidx.navigation3.runtime.NavKey
import com.app.builder.domain.gateway.UseCases
import com.app.builder.ui.feature.account.SessionStore
import com.app.builder.ui.lifecycle.hostViewModel
import com.app.builder.ui.navigation.Screen

/**
 * The design section routes: the colors, shapes and typography of the design system, and the catalogs of its components and features.
 *
 * @param useCases The use cases.
 */
fun EntryProviderScope<NavKey>.designProvider(useCases: UseCases) {
    entry<Screen.DesignColors> {
        DesignColorsScreen(
            sessionStore = hostViewModel(key = SessionStore.KEY) { SessionStore.get(useCases = useCases) },
            store = viewModel { DesignScreenStore() },
        )
    }
    entry<Screen.DesignShapes> {
        DesignShapesScreen(
            sessionStore = hostViewModel(key = SessionStore.KEY) { SessionStore.get(useCases = useCases) },
            store = viewModel { DesignScreenStore() },
        )
    }
    entry<Screen.DesignTypography> {
        DesignTypographyScreen(
            sessionStore = hostViewModel(key = SessionStore.KEY) { SessionStore.get(useCases = useCases) },
        )
    }
    entry<Screen.DesignComponents> {
        DesignComponentsScreen(
            sessionStore = hostViewModel(key = SessionStore.KEY) { SessionStore.get(useCases = useCases) },
        )
    }
    entry<Screen.DesignFeatures> {
        DesignFeaturesScreen(
            sessionStore = hostViewModel(key = SessionStore.KEY) { SessionStore.get(useCases = useCases) },
        )
    }
}
