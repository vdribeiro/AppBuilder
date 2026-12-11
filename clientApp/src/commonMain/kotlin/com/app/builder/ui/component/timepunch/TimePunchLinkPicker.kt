package com.app.builder.ui.component.timepunch

import kotlin.time.Instant
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.persistentSetOf
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.tooling.preview.PreviewLightDark
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.app.builder.core.locale.getLocalDateTime
import com.app.builder.core.security.uuid
import com.app.builder.data.storage.AppFile
import com.app.builder.domain.TimePunch
import com.app.builder.domain.gateway.authentication.AuthenticationUseCases
import com.app.builder.domain.gateway.timepunch.TimePunchUseCases
import com.app.builder.domain.gateway.user.UserUseCases
import com.app.builder.ui.InjectTranslations
import com.app.builder.ui.Preview
import com.app.builder.ui.component.filters.FiltersAction
import com.app.builder.ui.component.filters.FiltersState
import com.app.builder.ui.component.link.Link
import com.app.builder.ui.component.link.LinkPicker
import com.app.builder.ui.component.link.LinkPickerAction
import com.app.builder.ui.component.link.LinkPickerState
import com.app.builder.ui.component.link.LinkPickerStore
import com.app.builder.ui.feature.timepunch.TimePunchItem
import com.app.builder.ui.feature.timepunch.TimePunchList
import com.app.builder.ui.store.Store
import com.app.builder.ui.store.previewStore

/**
 * Creates the store of a time punch picker, picking from every time punch that is not deleted, with the time punch list filters.
 *
 * @param timePunchUseCases Use cases used to observe every time punch.
 * @param userUseCases Use cases used to observe the users that punched the clock.
 * @param authenticationUseCases Use cases used to observe the current user.
 * @param single Whether at most one time punch is ticked.
 * @return The time punch picker store.
 */
internal fun timePunchLinkPickerStore(
    timePunchUseCases: TimePunchUseCases,
    userUseCases: UserUseCases,
    authenticationUseCases: AuthenticationUseCases,
    single: Boolean = false
): LinkPickerStore<TimePunchItem, TimePunchItem> = LinkPickerStore(
    state = LinkPickerState(filters = timePunchFilterDefaults),
    candidates = combine(
        flow = timePunchUseCases.observeTimePunches(),
        flow2 = userUseCases.observeUsers(),
        flow3 = authenticationUseCases.observeCurrentUser()
    ) { timePunches, users, currentUser ->
        timePunches.filter { it.deletedAt == null }.named(users = users, currentUser = currentUser)
    },
    filters = flow { emitAll(flow = AppFile.TimePunchPreferences.cache().map { it ?: timePunchFilterDefaults }) },
    uuid = { it.timePunch.uuid },
    single = single,
    toItems = { candidates, filters, _ ->
        candidates.filtered(actionBarData = filters.copy(showDeleted = false))
    }
)

/**
 * A dialog to tick the time punches to link, shown while the picker is open.
 *
 * @param store Provides the time punch picker state and receives its actions.
 * @param filtersStore The time punch list filters.
 * @param title The title of the dialog, translated.
 * @param onConfirm Callback for when the dialog is saved, with the ticked time punches as links named by their user and localized time.
 */
@Composable
fun TimePunchLinkPicker(
    store: Store<LinkPickerState<TimePunchItem, TimePunchItem>, LinkPickerAction>,
    filtersStore: Store<FiltersState, FiltersAction>,
    title: String = "",
    onConfirm: (ImmutableList<Link>) -> Unit = {},
) {
    val state by store.stateFlow.collectAsStateWithLifecycle()
    val visibleProperties = remember(state.filters.visibleProperties) { state.filters.visibleProperties.toTimePunchProperties() }

    LinkPicker(
        modifier = Modifier.testTag(tag = "time_punch_picker"),
        store = store,
        filtersStore = filtersStore,
        title = title,
        onConfirm = { timePunches ->
            onConfirm(
                timePunches.map {
                    Link(
                        uuid = it.timePunch.uuid,
                        name = listOfNotNull(it.userName, getLocalDateTime(utc = it.timePunch.time.toString())).joinToString(separator = " · ")
                    )
                }.toImmutableList()
            )
        },
    ) { items, onClick ->
        TimePunchList(items = items, visibleProperties = visibleProperties, checkedUuids = state.picked, onClick = { onClick(it.timePunch.uuid.toString()) })
    }
}

@PreviewLightDark
@Composable
private fun TimePunchLinkPickerPreview() = Preview {
    InjectTranslations(translations = mapOf("nfc_pick_entity" to "Pick an item"))
    val userUuid = uuid()
    val picked = TimePunch(userUuid = userUuid, time = Instant.parse(input = "2026-11-09T09:00:00Z"))
    TimePunchLinkPicker(
        store = previewStore(
            initialState = LinkPickerState(
                open = true,
                picked = persistentSetOf(picked.uuid),
                filters = timePunchFilterDefaults,
                items = persistentListOf(
                    TimePunchItem(timePunch = picked, userName = "Vitor Ribeiro"),
                    TimePunchItem(timePunch = TimePunch(userUuid = userUuid, time = Instant.parse(input = "2026-11-09T18:00:00Z")), userName = "Vitor Ribeiro")
                ),
            )
        ),
        filtersStore = previewStore(initialState = FiltersState()),
        title = "nfc_pick_entity",
    )
}
