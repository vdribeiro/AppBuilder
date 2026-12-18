package com.app.builder.ui.navigation.registry

import kotlin.time.Instant
import kotlin.uuid.Uuid
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.toPersistentList
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import com.app.builder.core.flow.Dispatcher
import com.app.builder.core.telemetry.Telemetry
import com.app.builder.domain.gateway.authentication.AuthenticationUseCases
import com.app.builder.domain.gateway.registry.RegistryUseCases
import com.app.builder.domain.gateway.registry.AccountEvent
import com.app.builder.domain.gateway.registry.RegistryEntry
import com.app.builder.domain.gateway.registry.accountEvent
import com.app.builder.domain.gateway.registry.toActivity
import com.app.builder.domain.gateway.registry.toNewDeviceRequests
import com.app.builder.domain.gateway.user.UserUseCases
import com.app.builder.domain.registry.Registry
import com.app.builder.ui.feature.registry.RegistryReportItem
import com.app.builder.ui.feature.registry.RegistryReportKind
import com.app.builder.ui.feature.registry.toRegistryItem
import com.app.builder.ui.navigation.Router
import com.app.builder.ui.navigation.Screen
import com.app.builder.ui.store.Store

/**
 * Store backing the Registry Report Screen, computing the report of the chosen user over the chosen range from the registries: the registries of the requests the user made and of the events of its account, newest first.
 * The report is for the current user until another one is chosen.
 *
 * @param state Initial Registry Report Screen state.
 * @property router Router used to open a registry.
 * @property registryUseCases Use cases used to observe the registries.
 * @property userUseCases Use cases used to observe the names of the users.
 * @property authenticationUseCases Use cases used to observe the current user.
 */
class RegistryReportScreenStore(
    state: RegistryReportScreenState,
    private val router: Router,
    private val registryUseCases: RegistryUseCases,
    private val userUseCases: UserUseCases,
    private val authenticationUseCases: AuthenticationUseCases,
): Store<RegistryReportScreenState, RegistryReportScreenAction>(initialState = state) {
    init {
        setup()
    }

    override fun reducer(state: RegistryReportScreenState, action: RegistryReportScreenAction) {
        super.reducer(state = state, action = action)
        when (action) {
            is RegistryReportScreenAction.ChangeUser -> updateState { it.copy(userUuid = action.userUuid) }
            is RegistryReportScreenAction.ChangeFrom -> updateState { it.copy(from = action.from) }
            is RegistryReportScreenAction.ChangeTo -> updateState { it.copy(to = action.to) }
            is RegistryReportScreenAction.SelectRegistry -> selectRegistry(action = action)
        }
    }

    /**
     * The values the report is computed for.
     *
     * @property userUuid UUID of the user the report is for, or `null` when there is none.
     * @property from Start of the range.
     * @property to End of the range.
     */
    private data class Configuration(
        val userUuid: Uuid?,
        val from: Instant,
        val to: Instant,
    )

    /**
     * The computed report.
     *
     * @property logins Number of logins.
     * @property tagWarnings Number of logins with a tag that failed the check of its place.
     * @property lastActivity Time of the latest request the user made, or `null` when it made none.
     * @property items Activity of the user, newest first.
     */
    private data class Report(
        val logins: Int,
        val tagWarnings: Int,
        val lastActivity: Instant?,
        val items: ImmutableList<RegistryReportItem>,
    )

    /**
     * Chooses the current user when no user is chosen, then observes the usernames, and computes the report again whenever its configuration or the registries change.
     *
     * @return The [Job] representing this execution.
     */
    private fun setup(): Job = launch(id = "setup") {
        Telemetry.info(tag = TAG, message = "Setup")

        val currentUserFlow = authenticationUseCases.observeCurrentUser().toStateFlow(initialValue = null)
        val configurationFlow = stateFlow
            .map { Configuration(userUuid = it.userUuid, from = it.from, to = it.to) }
            .distinctUntilChanged()

        combine(
            flow = userUseCases.observeUsers().toStateFlow(initialValue = emptyList()),
            flow2 = currentUserFlow,
            flow3 = configurationFlow.map { it.userUuid }.distinctUntilChanged()
        ) { users, currentUser, userUuid ->
            (users + listOfNotNull(currentUser)).firstOrNull { it.uuid == userUuid }?.name
        }.observe(id = "userName") { userName ->
            updateState { it.copy(userName = userName) }
        }

        combine(
            flow = registryUseCases.observeRegistries().toStateFlow(initialValue = emptyList()),
            flow2 = configurationFlow
        ) { entries, configuration ->
            val userUuid = configuration.userUuid ?: return@combine null
            val newDeviceRequests = entries.toNewDeviceRequests(userUuid = userUuid)
            val activity = entries.toActivity(userUuid = userUuid, from = configuration.from, to = configuration.to)
            val events = activity.mapNotNull { it.registry.accountEvent }
            Report(
                logins = events.count { it.login },
                tagWarnings = events.count { it.tagWarning },
                lastActivity = activity.firstOrNull { it.registry.userUuid == userUuid }?.registry?.requestUtc,
                items = activity.map { it.toItem(newDevice = it.registry.requestUuid in newDeviceRequests) }.toPersistentList()
            )
        }
            .flowOn(context = Dispatcher.Default)
            .observe(id = "report") { report ->
                if (report == null) return@observe
                updateState { it.copy(logins = report.logins, tagWarnings = report.tagWarnings, lastActivity = report.lastActivity, items = report.items) }
            }

        if (stateFlow.value.userUuid == null) {
            val userUuid = currentUserFlow.first { it != null }?.uuid
            updateState { if (it.userUuid == null) it.copy(userUuid = userUuid) else it }
        }

        Telemetry.info(tag = TAG, message = "Setup complete")
    }

    /**
     * Opens the selected registry.
     *
     * @param action Action carrying the request UUID of the selected registry.
     * @return The [Job] representing this execution.
     */
    private fun selectRegistry(action: RegistryReportScreenAction.SelectRegistry): Job = launch(id = "selectRegistry") {
        router.navigate(screen = Screen.RegistryDetail(uuid = action.registryUuid), option = Router.NavOption.REPLACE_LAST)
    }

    /**
     * Maps this registry entry to the item shown for it: its kind, the event of its account, or else what its request did and to which type of entity with the name of the entity when it is known, and the device it was made from.
     *
     * @param newDevice Whether the registry is the first of its device for the user of the report.
     * @return The [RegistryReportItem] of the registry.
     */
    private fun RegistryEntry.toItem(newDevice: Boolean): RegistryReportItem {
        val item = toRegistryItem()
        val event = registry.accountEvent
        return RegistryReportItem(
            key = registry.requestUuid.toString(),
            kind = when (event) {
                AccountEvent.PASSWORD_LOGIN, AccountEvent.TAG_LOGIN, AccountEvent.TAG_LOGIN_OUT_OF_PLACE, AccountEvent.TAG_LOGIN_LOCATION_UNKNOWN -> RegistryReportKind.LOGIN
                AccountEvent.LOGOUT -> RegistryReportKind.LOGOUT
                AccountEvent.PASSWORD_CHANGED, AccountEvent.PASSWORD_SET, AccountEvent.PASSWORD_RESET -> RegistryReportKind.PASSWORD
                AccountEvent.PIN_SET, AccountEvent.PIN_REMOVED, AccountEvent.PIN_RESET -> RegistryReportKind.PIN
                AccountEvent.TAG_CREATED, AccountEvent.TAG_REMOVED -> RegistryReportKind.TAG
                null -> when (item.action.uppercase()) {
                    "POST", "PUT", "PATCH" -> RegistryReportKind.SAVED
                    "DELETE" -> RegistryReportKind.DELETED
                    "GET" -> RegistryReportKind.VIEWED
                    else -> RegistryReportKind.OTHER
                }
            },
            title = event?.let { "report_registry_event_${it.name.lowercase()}" } ?: "registry_request_type_${item.action.lowercase()}",
            subject = registry.entityType?.takeIf { event == null }?.let { "registry_entity_type_${it.name.lowercase()}" },
            time = registry.requestUtc.toString(),
            text = listOfNotNull(item.entityName.takeIf { event == null }, registry.device).joinToString(separator = " · "),
            note = "report_registry_new_device".takeIf { newDevice },
            warning = "report_registry_tag_warning".takeIf { event?.tagWarning == true },
            registryUuid = registry.requestUuid.toString()
        )
    }

    /** The brand and model of the device the request was made from. */
    private val Registry.device: String
        get() = "$brand $model"

    companion object {
        private const val TAG = "RegistryReportScreenStore"
    }
}
