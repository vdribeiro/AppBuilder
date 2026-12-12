package com.app.builder.ui.navigation.translations

import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation3.runtime.EntryProviderScope
import androidx.navigation3.runtime.NavKey
import com.app.builder.domain.gateway.UseCases
import com.app.builder.ui.component.session.SessionStore
import com.app.builder.ui.component.translation.translationFiltersStore
import com.app.builder.ui.lifecycle.hostViewModel
import com.app.builder.ui.navigation.Screen

/**
 * The translations route.
 *
 * @param useCases The use cases.
 */
fun EntryProviderScope<NavKey>.translationsProvider(useCases: UseCases) {
    entry<Screen.Translations> {
        TranslationsScreen(
            sessionStore = hostViewModel(key = SessionStore.KEY) { SessionStore.get(useCases = useCases) },
            filtersStore = translationFiltersStore(),
            store = viewModel { TranslationsScreenStore(state = TranslationsScreenState(), translationUseCases = useCases.translationUseCases, authenticationUseCases = useCases.authenticationUseCases) },
        )
    }
}
