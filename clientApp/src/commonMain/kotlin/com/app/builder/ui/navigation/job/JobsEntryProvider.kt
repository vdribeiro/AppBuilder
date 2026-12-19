package com.app.builder.ui.navigation.job

import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation3.runtime.EntryProviderScope
import androidx.navigation3.runtime.NavKey
import com.app.builder.domain.gateway.UseCases
import com.app.builder.ui.navigation.Screen

/**
 * The jobs routes.
 *
 * @param useCases The use cases.
 */
fun EntryProviderScope<NavKey>.jobsProvider(useCases: UseCases) {
    entry<Screen.Jobs> {
        JobsScreen(
            store = viewModel { JobsScreenStore(state = JobsScreenState(), jobUseCases = useCases.jobUseCases) },
        )
    }
}
