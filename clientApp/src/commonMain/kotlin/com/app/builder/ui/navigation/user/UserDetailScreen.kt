package com.app.builder.ui.navigation.user

import kotlinx.collections.immutable.toImmutableList
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.tooling.preview.PreviewLightDark
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.app.builder.core.security.toUuid
import com.app.builder.core.security.uuid
import com.app.builder.domain.EntityType
import com.app.builder.domain.account.Account
import com.app.builder.domain.building.Building
import com.app.builder.domain.equipment.Equipment
import com.app.builder.domain.permission.PermissionType
import com.app.builder.domain.user.User
import com.app.builder.ui.InjectTranslations
import com.app.builder.ui.LocalSplitScreen
import com.app.builder.ui.Preview
import com.app.builder.ui.component.actionbar.ActionBar
import com.app.builder.ui.component.field.LinkItem
import com.app.builder.ui.component.field.LinkSection
import com.app.builder.ui.component.filters.FiltersAction
import com.app.builder.ui.component.filters.FiltersState
import com.app.builder.ui.component.link.LinkPickerAction
import com.app.builder.ui.component.link.LinkPickerState
import com.app.builder.ui.component.link.toLinkItem
import com.app.builder.ui.component.navigation.Navigation
import com.app.builder.ui.component.navigation.NavigationRoute
import com.app.builder.ui.core.overlay.Snackbar
import com.app.builder.ui.feature.account.AccountDialog
import com.app.builder.ui.feature.account.AccountForm
import com.app.builder.ui.feature.account.SessionState
import com.app.builder.ui.feature.account.matching
import com.app.builder.ui.feature.account.toPermissionItems
import com.app.builder.ui.feature.account.toRoleItem
import com.app.builder.ui.feature.account.toRoleItems
import com.app.builder.ui.feature.building.BuildingItem
import com.app.builder.ui.feature.building.BuildingLinkPicker
import com.app.builder.ui.feature.equipment.EquipmentItem
import com.app.builder.ui.feature.equipment.EquipmentLinkPicker
import com.app.builder.ui.feature.user.UserCard
import com.app.builder.ui.feature.user.UserItem
import com.app.builder.ui.getTranslation
import com.app.builder.ui.navigation.LocalRouter
import com.app.builder.ui.navigation.Router
import com.app.builder.ui.navigation.Screen
import com.app.builder.ui.screen.Screen
import com.app.builder.ui.store.Store
import com.app.builder.ui.store.previewStore

/**
 * The user-facing User Detail Screen, showing a single user.
 *
 * @param sessionStore The session store shared by every screen.
 * @param filtersStore The user filters shared by every user screen, shown when the user list is beside this screen.
 * @param buildingFiltersStore The building list filters, shown in the building picker.
 * @param buildingPickerStore Provides the building picker state and receives its actions.
 * @param equipmentFiltersStore The equipment list filters, shown in the equipment picker.
 * @param equipmentPickerStore Provides the equipment picker state and receives its actions.
 * @param store Provides the user detail state and receives its actions.
 */
@Composable
fun UserDetailScreen(
    sessionStore: Store<SessionState, Unit>,
    filtersStore: Store<FiltersState, FiltersAction>,
    buildingFiltersStore: Store<FiltersState, FiltersAction>,
    buildingPickerStore: Store<LinkPickerState<Building, BuildingItem>, LinkPickerAction>,
    equipmentFiltersStore: Store<FiltersState, FiltersAction>,
    equipmentPickerStore: Store<LinkPickerState<Equipment, EquipmentItem>, LinkPickerAction>,
    store: Store<UserDetailScreenState, UserDetailScreenAction>,
) {
    val state by store.stateFlow.collectAsStateWithLifecycle()
    val user = state.item?.user
    val account = state.account
    val deleted = user?.deletedAt != null
    val deletable = state.accountReadable && (account == null || account.deletedAt != null)

    val router = LocalRouter.current
    val splitScreen = LocalSplitScreen.current

    Screen(
        onBackClick = { router.back() },
        topBar = {
            ActionBar(
                sessionStore = sessionStore,
                filtersStore = filtersStore.takeIf { splitScreen },
                entityType = EntityType.USER,
                ownerUuid = state.item?.user?.uuid,
                linksEditable = state.buildingLinks.canEdit || state.equipmentLinks.canEdit,
                deleted = deleted,
                onAddClick = if (splitScreen && !state.editing) {
                    { router.navigate(screen = Screen.UserDetail(uuid = uuid().toString(), new = true), option = Router.NavOption.REPLACE_LAST) }
                } else null,
                onEditClick = if (user != null && !state.editing && !deleted) {
                    { store.send(action = UserDetailScreenAction.Edit) }
                } else null,
                onSaveClick = if (state.editing) {
                    { store.send(action = UserDetailScreenAction.Save) }
                } else null,
                onCancelClick = if (state.editing) {
                    { store.send(action = UserDetailScreenAction.Cancel) }
                } else null,
                onDeleteClick = if (user != null && !state.editing && (deletable || deleted)) {
                    { store.send(action = if (it) UserDetailScreenAction.Delete else UserDetailScreenAction.Restore) }
                } else null,
            )
        },
        bottomBar = { Navigation(sessionStore = sessionStore, selected = NavigationRoute.USER) },
        snackbarHost = {
            state.message?.let {
                Snackbar(
                    message = getTranslation(key = it, args = state.messageArgs.toTypedArray()),
                    onDismiss = { store.send(action = UserDetailScreenAction.DismissMessage) }
                )
            }
        },
    ) {
        Column(modifier = Modifier.fillMaxSize().verticalScroll(state = rememberScrollState())) {
            UserCard(
                item = state.item,
                enabled = user != null && state.editing && state.userWritable,
                onNameChange = { store.send(action = UserDetailScreenAction.ChangeName(name = it)) },
                links = {
                    val accountCreatable = state.editing && state.accountWritable && account == null
                    if (user != null && state.accountReadable && (account != null || accountCreatable)) LinkSection(
                        label = "user_account",
                        items = listOfNotNull(
                            account?.let { LinkItem(uuid = it.userUuid.toString(), name = it.username, deleted = it.deletedAt != null) }
                                ?: state.accountForm?.let { LinkItem(uuid = user.uuid.toString(), name = it.username) }
                        ).toImmutableList(),
                        editing = accountCreatable,
                        collapsible = false,
                        linkLabel = "user_link_account",
                        onLinkClick = { store.send(action = UserDetailScreenAction.OpenAccountDialog) },
                        onRemove = { store.send(action = UserDetailScreenAction.RemoveAccount) },
                        onClick = if (state.editing || account == null) null else { item -> router.navigate(screen = Screen.Account(uuid = item.uuid)) }
                    )
                    if (user != null && state.buildingLinks.canRead) LinkSection(
                        label = "user_buildings",
                        items = state.buildings.map { it.toLinkItem() }.toImmutableList(),
                        editing = state.editing && state.buildingLinks.canEdit,
                        linkLabel = "user_link_buildings",
                        onLinkClick = { buildingPickerStore.send(action = LinkPickerAction.Open(picked = state.buildings.map { it.uuid }.toSet())) },
                        onRemove = { item -> item.uuid.toUuid()?.let { store.send(action = UserDetailScreenAction.RemoveBuilding(buildingUuid = it)) } },
                        onClick = { item -> router.navigate(screen = Screen.BuildingDetail(uuid = item.uuid)) }
                    )
                    if (user != null && state.equipmentLinks.canRead) LinkSection(
                        label = "user_equipments",
                        items = state.equipments.map { it.toLinkItem() }.toImmutableList(),
                        editing = state.editing && state.equipmentLinks.canEdit,
                        linkLabel = "user_link_equipments",
                        onLinkClick = { equipmentPickerStore.send(action = LinkPickerAction.Open(picked = state.equipments.map { it.uuid }.toSet())) },
                        onRemove = { item -> item.uuid.toUuid()?.let { store.send(action = UserDetailScreenAction.RemoveEquipment(equipmentUuid = it)) } },
                        onClick = { item -> router.navigate(screen = Screen.EquipmentDetail(uuid = item.uuid)) }
                    )
                },
            )
        }
    }

    state.accountDialog?.let { form ->
        AccountDialog(
            modifier = Modifier.testTag(tag = "account_dialog"),
            title = "user_link_account_title",
            username = form.username,
            onUsernameChange = { store.send(action = UserDetailScreenAction.ChangeAccountUsername(username = it)) },
            password = form.password,
            onPasswordChange = { store.send(action = UserDetailScreenAction.ChangeAccountPassword(password = it)) },
            permissions = remember(key1 = form.permissions) { form.permissions.toPermissionItems() },
            onPermissionToggled = { store.send(action = UserDetailScreenAction.ToggleAccountPermission(permission = it)) },
            roles = remember(key1 = state.roles) { state.roles.toRoleItems() },
            role = remember(key1 = state.roles, key2 = form.permissions, key3 = form.preferredRoleUuid) {
                state.roles.matching(permissions = form.permissions, preferred = form.preferredRoleUuid)?.toRoleItem()
            },
            onRoleSelected = { store.send(action = UserDetailScreenAction.SelectAccountRole(roleUuid = it.id)) },
            onSave = { store.send(action = UserDetailScreenAction.ConfirmAccountDialog) },
            onDismiss = { store.send(action = UserDetailScreenAction.CloseAccountDialog) }
        )
    }

    BuildingLinkPicker(
        store = buildingPickerStore,
        filtersStore = buildingFiltersStore,
        title = "user_link_buildings_title",
        onConfirm = { store.send(action = UserDetailScreenAction.SetBuildings(buildings = it)) }
    )

    EquipmentLinkPicker(
        store = equipmentPickerStore,
        filtersStore = equipmentFiltersStore,
        title = "user_link_equipments_title",
        onConfirm = { store.send(action = UserDetailScreenAction.SetEquipments(equipments = it)) }
    )
}

@PreviewLightDark
@Composable
private fun UserDetailScreenPreview() = Preview {
    InjectTranslations(
        translations = mapOf(
            "user_name" to "Name",
            "user_account" to "Account",
        )
    )
    val user = User(name = "Vitor Ribeiro")
    UserDetailScreen(
        sessionStore = previewStore(initialState = SessionState()),
        filtersStore = previewStore(initialState = FiltersState()),
        buildingFiltersStore = previewStore(initialState = FiltersState()),
        buildingPickerStore = previewStore(initialState = LinkPickerState()),
        equipmentFiltersStore = previewStore(initialState = FiltersState()),
        equipmentPickerStore = previewStore(initialState = LinkPickerState()),
        store = previewStore(
            initialState = UserDetailScreenState(
                item = UserItem(user = user),
                account = Account(userUuid = user.uuid, username = "vribeiro"),
                accountReadable = true
            )
        )
    )
}

@PreviewLightDark
@Composable
private fun UserDetailScreenEditingPreview() = Preview {
    InjectTranslations(
        translations = mapOf(
            "user_name" to "Name",
            "user_account" to "Account",
            "user_link_account" to "Create account",
        )
    )
    UserDetailScreen(
        sessionStore = previewStore(initialState = SessionState()),
        filtersStore = previewStore(initialState = FiltersState()),
        buildingFiltersStore = previewStore(initialState = FiltersState()),
        buildingPickerStore = previewStore(initialState = LinkPickerState()),
        equipmentFiltersStore = previewStore(initialState = FiltersState()),
        equipmentPickerStore = previewStore(initialState = LinkPickerState()),
        store = previewStore(
            initialState = UserDetailScreenState(
                item = UserItem(user = User(name = "Vitor Ribeiro")),
                userWritable = true,
                accountReadable = true,
                accountWritable = true,
                accountForm = AccountForm(username = "vribeiro"),
                editing = true
            )
        )
    )
}

@PreviewLightDark
@Composable
private fun UserDetailScreenAccountDialogPreview() = Preview {
    InjectTranslations(
        translations = mapOf(
            "user_link_account_title" to "Create account",
            "account_username" to "Username",
            "account_password" to "Password",
            "permission_title" to "Permissions",
            "permission_mine" to "Mine",
            "permission_all" to "All",
        )
    )
    UserDetailScreen(
        sessionStore = previewStore(initialState = SessionState()),
        filtersStore = previewStore(initialState = FiltersState()),
        buildingFiltersStore = previewStore(initialState = FiltersState()),
        buildingPickerStore = previewStore(initialState = LinkPickerState()),
        equipmentFiltersStore = previewStore(initialState = FiltersState()),
        equipmentPickerStore = previewStore(initialState = LinkPickerState()),
        store = previewStore(
            initialState = UserDetailScreenState(
                item = UserItem(user = User(name = "Vitor Ribeiro")),
                accountReadable = true,
                accountWritable = true,
                accountDialog = AccountForm(username = "vribeiro", permissions = mapOf(PermissionType.TASK to PermissionType.TASK.full, PermissionType.USER to PermissionType.USER.readOnly)),
                editing = true
            )
        )
    )
}
