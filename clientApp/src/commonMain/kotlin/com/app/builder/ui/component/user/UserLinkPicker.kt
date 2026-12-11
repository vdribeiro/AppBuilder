package com.app.builder.ui.component.user

import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.persistentSetOf
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.flow.Flow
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
import com.app.builder.data.storage.AppFile
import com.app.builder.domain.User
import com.app.builder.domain.gateway.account.AccountUseCases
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
import com.app.builder.ui.feature.user.UserItem
import com.app.builder.ui.feature.user.UserList
import com.app.builder.ui.store.Store
import com.app.builder.ui.store.previewStore

/**
 * Creates the store of a user picker, picking from every user that is not deleted, with the user list filters.
 *
 * @param userUseCases Use cases used to observe every user.
 * @param single Whether at most one user is ticked.
 * @return The user picker store.
 */
internal fun userLinkPickerStore(userUseCases: UserUseCases, single: Boolean = false): LinkPickerStore<User, UserItem> =
    userLinkPickerStore(candidates = userUseCases.observeUsers().map { users -> users.filter { it.deletedAt == null } }, single = single)

/**
 * Creates the store of an account picker, picking from every user that is not deleted and has an active account, with the user list filters.
 * A picked user's uuid identifies their account.
 *
 * @param userUseCases Use cases used to observe every user.
 * @param accountUseCases Use cases used to observe every account.
 * @param single Whether at most one user is ticked.
 * @return The account picker store.
 */
internal fun accountLinkPickerStore(userUseCases: UserUseCases, accountUseCases: AccountUseCases, single: Boolean = false): LinkPickerStore<User, UserItem> =
    userLinkPickerStore(
        candidates = combine(flow = userUseCases.observeUsers(), flow2 = accountUseCases.observeAccounts()) { users, accounts ->
            val active = accounts.filter { it.deletedAt == null }.mapTo(destination = mutableSetOf()) { it.userUuid }
            users.filter { it.deletedAt == null && it.uuid in active }
        },
        single = single
    )

/**
 * Creates the store of a user picker, picking from [candidates], with the user list filters.
 *
 * @param candidates The users that can be picked.
 * @param single Whether at most one user is ticked.
 * @return The user picker store.
 */
private fun userLinkPickerStore(candidates: Flow<List<User>>, single: Boolean): LinkPickerStore<User, UserItem> = LinkPickerStore(
    state = LinkPickerState(filters = userFilterDefaults),
    candidates = candidates,
    filters = flow { emitAll(flow = AppFile.UserPreferences.cache().map { it ?: userFilterDefaults }) },
    uuid = { it.uuid },
    single = single,
    toItems = { candidates, filters, _ ->
        candidates.filtered(actionBarData = filters.copy(showDeleted = false)).map { it.toUserItem() }
    }
)

/**
 * A dialog to tick the users to link, shown while the picker is open.
 *
 * @param store Provides the user picker state and receives its actions.
 * @param filtersStore The user list filters.
 * @param title The title of the dialog, translated.
 * @param onConfirm Callback for when the dialog is saved, with the ticked users as links.
 */
@Composable
fun UserLinkPicker(
    store: Store<LinkPickerState<User, UserItem>, LinkPickerAction>,
    filtersStore: Store<FiltersState, FiltersAction>,
    title: String = "",
    onConfirm: (ImmutableList<Link>) -> Unit = {},
) {
    val state by store.stateFlow.collectAsStateWithLifecycle()
    val visibleProperties = remember(state.filters.visibleProperties) { state.filters.visibleProperties.toUserProperties() }

    LinkPicker(
        modifier = Modifier.testTag(tag = "user_picker"),
        store = store,
        filtersStore = filtersStore,
        title = title,
        onConfirm = { users -> onConfirm(users.map { Link(uuid = it.uuid, name = it.name) }.toImmutableList()) },
    ) { items, onClick ->
        UserList(items = items, visibleProperties = visibleProperties, checkedUuids = state.picked, onClick = { onClick(it.user.uuid.toString()) })
    }
}

@PreviewLightDark
@Composable
private fun UserLinkPickerPreview() = Preview {
    InjectTranslations(translations = mapOf("building_link_users_title" to "Link users"))
    val picked = User(name = "Vitor Ribeiro")
    UserLinkPicker(
        store = previewStore(
            initialState = LinkPickerState(
                open = true,
                picked = persistentSetOf(picked.uuid),
                filters = userFilterDefaults,
                items = persistentListOf(UserItem(user = picked), UserItem(user = User(name = "Jane Doe"))),
            )
        ),
        filtersStore = previewStore(initialState = FiltersState()),
        title = "building_link_users_title",
    )
}
