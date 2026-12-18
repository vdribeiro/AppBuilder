package com.app.builder.ui.component.actionbar

import kotlin.uuid.Uuid
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.persistentMapOf
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.tooling.preview.PreviewLightDark
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.app.builder.core.config.ClientFlags
import com.app.builder.data.resource.ImageResource
import com.app.builder.domain.EntityType
import com.app.builder.domain.account.Account
import com.app.builder.domain.permission.PermissionAction
import com.app.builder.domain.permission.PermissionScope
import com.app.builder.domain.permission.PermissionType
import com.app.builder.domain.permission.fullPermissions
import com.app.builder.domain.user.User
import com.app.builder.test.ExcludeFromTesting
import com.app.builder.ui.Preview
import com.app.builder.ui.component.bar.AvatarButton
import com.app.builder.ui.component.bar.EntityActions
import com.app.builder.ui.component.bar.LoginButton
import com.app.builder.ui.component.bar.StatusIcons
import com.app.builder.ui.component.bar.TopActionBar
import com.app.builder.ui.component.filters.FiltersAction
import com.app.builder.ui.component.filters.FiltersState
import com.app.builder.ui.component.filters.StoreFilters
import com.app.builder.ui.component.filters.StoreFiltersButton
import com.app.builder.ui.component.image.toImage
import com.app.builder.ui.core.image.Image
import com.app.builder.ui.feature.account.SessionState
import com.app.builder.ui.navigation.LocalRouter
import com.app.builder.ui.navigation.Screen
import com.app.builder.ui.store.Store
import com.app.builder.ui.store.previewStore

/**
 * Renders a [TopActionBar] showing the current session, the screen's entity buttons and, when given, the list filters.
 * The status icons are shown only while a user is signed in.
 * The report button needs the reports client feature flag.
 * The add button needs [PermissionAction.CREATE] on the [entityType], in any scope. The edit button needs [PermissionAction.EDIT]. The delete toggle needs [PermissionAction.DELETE] to delete and the [PermissionType.restoreAction] of the entity to restore. The save button needs [PermissionAction.CREATE] or [PermissionAction.EDIT].
 * Edit, delete and restore are checked in [PermissionScope.MINE] when the current row is [mine], and in [PermissionScope.ALL] otherwise. The edit and save buttons also show when [linksEditable].
 *
 * @param sessionStore Store holding the current user, their account and the application status.
 * @param filtersStore Store holding the list filters to show, or `null` to hide the filters.
 * @param entityType Entity the actions are checked against, or `null` when the screen has no entity.
 * @param mine Whether the current row is one of the account's own.
 * @param ownerUuid The user the current row belongs to, or `null` when it belongs to no user. The row counts as [mine] when this is the user of the account.
 * @param linksEditable Whether the account can edit the links of the current row.
 * @param deleted Whether the current domain is deleted, which turns the delete toggle into restore.
 * @param onReportClick Called when the report button is clicked, or `null` to hide it.
 * @param onAddClick Called when the add button is clicked, or `null` to hide it.
 * @param onEditClick Called when the edit button is clicked, or `null` to hide it.
 * @param onSaveClick Called when the save button is clicked, or `null` to hide it.
 * @param onCancelClick Called when the cancel button is clicked, or `null` to hide it.
 * @param onDeleteClick Called with `true` to delete and `false` to restore when the delete toggle is clicked, or `null` to hide it.
 */
@Composable
fun ActionBar(
    sessionStore: Store<SessionState, Unit>,
    filtersStore: Store<FiltersState, FiltersAction>? = null,
    entityType: EntityType? = null,
    mine: Boolean = false,
    ownerUuid: Uuid? = null,
    linksEditable: Boolean = false,
    deleted: Boolean = false,
    onReportClick: (() -> Unit)? = null,
    onAddClick: (() -> Unit)? = null,
    onEditClick: (() -> Unit)? = null,
    onSaveClick: (() -> Unit)? = null,
    onCancelClick: (() -> Unit)? = null,
    onDeleteClick: ((Boolean) -> Unit)? = null,
) {
    val router = LocalRouter.current
    val session by sessionStore.stateFlow.collectAsStateWithLifecycle()
    val flags by ClientFlags.flow.collectAsStateWithLifecycle()
    val filters = filtersStore?.stateFlow?.collectAsStateWithLifecycle()?.value ?: FiltersState()

    val account = session.account
    val scope = if (mine || (ownerUuid != null && ownerUuid == account?.userUuid)) PermissionScope.MINE else PermissionScope.ALL
    val creatable = entityType != null && account?.hasPermission(permissionType = entityType.permissionType, action = PermissionAction.CREATE, scope = PermissionScope.MINE) == true
    val editable = entityType != null && account?.hasPermission(permissionType = entityType.permissionType, action = PermissionAction.EDIT, scope = scope) == true
    val restorable = entityType != null && account?.hasPermission(permissionType = entityType.permissionType, action = entityType.permissionType.restoreAction, scope = scope) == true
    val deletable = entityType != null && account?.hasPermission(permissionType = entityType.permissionType, action = PermissionAction.DELETE, scope = scope) == true
    val user = session.user

    TopActionBar(
        modifier = Modifier
            .testTag(tag = "action_bar")
            .fillMaxWidth(),
        leading = {
            AvatarButton(
                name = user?.name,
                image = when {
                    !session.loaded -> null
                    user == null -> ImageResource.Kotlin.toImage()
                    else -> user.avatar?.let { Image(url = it) }
                },
                onClick = { router.navigate(screen = Screen.UserProfile) }
            )
            if (user != null) StatusIcons(synced = session.synced, clockTrusted = session.clockTrusted, sessionExpired = session.sessionExpired)
        },
        actions = {
            EntityActions(
                onReportClick = onReportClick?.takeIf { flags.reports },
                onAddClick = onAddClick?.takeIf { creatable },
                onEditClick = onEditClick?.takeIf { editable || linksEditable },
                onSaveClick = onSaveClick?.takeIf { editable || creatable || linksEditable },
                onCancelClick = onCancelClick,
                deleted = deleted,
                onDeleteClick = onDeleteClick?.takeIf { if (deleted) restorable else deletable },
            )
            if (filtersStore != null) StoreFiltersButton(filtersStore = filtersStore)
            if (session.loaded && user == null) LoginButton(onClick = { router.navigate(screen = Screen.Login) })
        },
        secondaryActions = if (filtersStore != null && filters.filtersExpanded) {
            {
                StoreFilters(filtersStore = filtersStore)
            }
        } else null,
    )
}

@PreviewLightDark
@Composable
private fun ActionBarLoggedOutPreview() = Preview {
    ActionBar(sessionStore = previewStore(initialState = SessionState(loaded = true)))
}

@PreviewLightDark
@Composable
private fun ActionBarListPreview() = Preview {
    ActionBar(
        sessionStore = previewStore(initialState = previewSession(synced = false)),
        filtersStore = previewStore(
            initialState = FiltersState(
                properties = persistentMapOf("title" to "Title", "state" to "State"),
                filtersExpanded = true,
                sortProperty = "title",
                visibleProperties = persistentListOf("title", "state"),
            )
        ),
        entityType = EntityType.TASK,
        onAddClick = {},
    )
}

@PreviewLightDark
@Composable
private fun ActionBarDetailPreview() = Preview {
    ActionBar(
        sessionStore = previewStore(initialState = previewSession()),
        entityType = EntityType.TASK,
        onEditClick = {},
        onDeleteClick = {},
    )
}

@PreviewLightDark
@Composable
private fun ActionBarEditPreview() = Preview {
    ActionBar(
        sessionStore = previewStore(initialState = previewSession()),
        entityType = EntityType.TASK,
        onSaveClick = {},
        onCancelClick = {},
    )
}

/**
 * Builds a signed in session whose account can write every entity, for previews.
 *
 * @param synced Whether the session shows as synced.
 * @return The preview session.
 */
@ExcludeFromTesting
private fun previewSession(synced: Boolean = true): SessionState {
    val user = User(name = "V R")
    return SessionState(
        loaded = true,
        user = user,
        account = Account(
            userUuid = user.uuid,
            username = "preview",
            permissions = fullPermissions,
        ),
        synced = synced,
    )
}
