package com.app.builder.ui.navigation.registry

import kotlinx.collections.immutable.toPersistentList
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.mapNotNull
import androidx.compose.runtime.snapshotFlow
import com.app.builder.core.config.ClientFlags
import com.app.builder.core.coroutine.Dispatcher
import com.app.builder.core.telemetry.Telemetry
import com.app.builder.data.storage.AppFile
import com.app.builder.domain.gateway.authentication.AuthenticationUseCases
import com.app.builder.domain.gateway.registry.RegistryUseCases
import com.app.builder.ui.feature.registry.filtered
import com.app.builder.ui.feature.registry.toRegistryItem
import com.app.builder.ui.feature.registry.toRegistryProperties
import com.app.builder.ui.navigation.Router
import com.app.builder.ui.navigation.Screen
import com.app.builder.ui.store.Store

/**
 * Store backing the registry list, combining registries with the shared action bar state to filter, sort, and select them.
 *
 * @param state Initial registry list state.
 * @property router The router used for navigation.
 * @property registryUseCases Use cases used to observe and sync registries.
 * @property authenticationUseCases Use cases used to observe the current user.
 */
class RegistryListScreenStore(
    state: RegistryListScreenState,
    private val router: Router,
    private val registryUseCases: RegistryUseCases,
    private val authenticationUseCases: AuthenticationUseCases
): Store<RegistryListScreenState, RegistryListScreenAction>(initialState = state) {
    init {
        setup()
    }

    override fun reducer(state: RegistryListScreenState, action: RegistryListScreenAction) {
        super.reducer(state = state, action = action)
        when (action) {
            is RegistryListScreenAction.SelectRegistry -> selectRegistry(action = action)
            RegistryListScreenAction.SyncRegistries -> syncRegistries()
        }
    }

    /**
     * Observes the registries and keeps the displayed list in sync.
     *
     * @return The [Job] representing this execution.
     */
    private fun setup(): Job = launch(id = "setup") {
        Telemetry.info(tag = TAG, message = "Setup")

        val registriesFlow = registryUseCases.observeRegistries().toStateFlow(initialValue = emptyList())
        val currentUserFlow = authenticationUseCases.observeCurrentUser().toStateFlow(initialValue = null)
        val actionBarDataFlow = AppFile.registryPreferences.cache()
            .mapNotNull { it }
            .distinctUntilChanged()
        val selectedUuidFlow = snapshotFlow { (router.backStack.lastOrNull { it is Screen.RegistryDetail } as? Screen.RegistryDetail)?.uuid }
            .distinctUntilChanged()
        launch(id = "selectedRegistry") {
            selectedUuidFlow.collect { uuid -> updateState { it.copy(openRegistryUuid = uuid, selectedRegistryUuid = uuid ?: it.selectedRegistryUuid) } }
        }

        combine(
            flow = registriesFlow,
            flow2 = actionBarDataFlow,
            flow3 = currentUserFlow,
        ) { registries, actionBarData, currentUser ->
            Triple(first = registries, second = actionBarData, third = currentUser)
        }.mapLatest { [registries, actionBarData, currentUser] ->
            registries.map { it.toRegistryItem() }.filtered(actionBarData = actionBarData, userUuid = currentUser?.uuid).toPersistentList() to actionBarData.visibleProperties.toRegistryProperties()
        }
            .flowOn(context = Dispatcher.Default)
            .observe(id = "filterRegistries") { [registries, visibleProperties] ->
                updateState { it.copy(registries = registries, visibleProperties = visibleProperties) }
                AppFile.registryPreferences.saveCount(count = registries.size)
            }

        Telemetry.info(tag = TAG, message = "Setup complete")
    }

    /**
     * Navigates to the detail screen of the selected registry.
     *
     * @param action Action carrying the request UUID of the selected registry.
     * @return The [Job] representing this execution.
     */
    private fun selectRegistry(action: RegistryListScreenAction.SelectRegistry): Job = launch(id = "selectRegistry") {
        router.navigate(screen = Screen.RegistryDetail(uuid = action.registryUuid), option = Router.NavOption.REPLACE_LAST)
    }

    /**
     * Requests a registries sync, while the [ClientFlags.syncOnShow] flag is on.
     *
     * @return The [Job] representing this execution, or `null` when the flag is off.
     */
    private fun syncRegistries(): Job? {
        if (!ClientFlags.value.syncOnShow) return null
        return launch(id = "syncRegistries") {
            registryUseCases.syncRegistries()
        }
    }

    companion object {
        private const val TAG = "RegistryListScreenStore"
    }
}
