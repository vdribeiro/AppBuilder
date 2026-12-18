package com.app.builder.ui.navigation.equipment

import kotlin.time.Instant
import kotlinx.collections.immutable.toImmutableList
import kotlinx.collections.immutable.toImmutableSet
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.firstOrNull
import com.app.builder.core.config.ClientFlags
import com.app.builder.core.locale.now
import com.app.builder.core.security.toUuid
import com.app.builder.core.telemetry.Telemetry
import com.app.builder.domain.buildingequipment.BuildingEquipment
import com.app.builder.domain.equipment.Equipment
import com.app.builder.domain.equipmentuser.EquipmentUser
import com.app.builder.domain.gateway.authentication.AuthenticationUseCases
import com.app.builder.domain.gateway.building.BuildingUseCases
import com.app.builder.domain.gateway.buildingequipment.BuildingEquipmentUseCases
import com.app.builder.domain.gateway.equipment.EquipmentUseCases
import com.app.builder.domain.gateway.equipmentuser.EquipmentUserUseCases
import com.app.builder.domain.permission.PermissionAction
import com.app.builder.domain.permission.PermissionScope
import com.app.builder.domain.permission.PermissionType
import com.app.builder.ui.component.link.Link
import com.app.builder.ui.component.link.linkChanges
import com.app.builder.ui.component.link.linkPermissions
import com.app.builder.ui.feature.equipment.EquipmentItem
import com.app.builder.ui.navigation.Router
import com.app.builder.ui.store.Store

/**
 * Store backing the Equipment Detail Screen, observing the equipment and its linked buildings and users while viewing it, and applying, saving and discarding edits while editing it.
 *
 * @param state Initial Equipment Detail Screen state.
 * @property router The router used for navigation.
 * @property buildingUseCases Use cases used to observe the buildings the current user can link and unlink.
 * @property equipmentUseCases Use cases used to observe and save the equipment.
 * @property buildingEquipmentUseCases Use cases used to observe and save the building equipments of the equipment.
 * @property equipmentUserUseCases Use cases used to observe and save the equipment users of the equipment.
 * @property authenticationUseCases Use cases used to observe the current account.
 * @property equipmentUuid UUID of the equipment being displayed.
 * @property new Whether the equipment is new and not stored yet, starting it in edit mode.
 */
class EquipmentDetailScreenStore(
    state: EquipmentDetailScreenState,
    private val router: Router,
    private val equipmentUseCases: EquipmentUseCases,
    private val buildingUseCases: BuildingUseCases,
    private val buildingEquipmentUseCases: BuildingEquipmentUseCases,
    private val equipmentUserUseCases: EquipmentUserUseCases,
    private val authenticationUseCases: AuthenticationUseCases,
    private val equipmentUuid: String,
    private val new: Boolean = false
): Store<EquipmentDetailScreenState, EquipmentDetailScreenAction>(initialState = state) {
    init {
        setup()
    }

    /**
     * Starts a [new] equipment in edit mode, then observes what the current account can do with the equipment and its links, and the equipment with [equipmentUuid] and its linked buildings and users, ignoring their changes while they're being edited.
     *
     * @return The [Job] representing this execution.
     */
    private fun setup(): Job = launch(id = "setup") {
        Telemetry.info(tag = TAG, message = "Setup")

        val uuid = equipmentUuid.toUuid() ?: run {
            Telemetry.info(tag = TAG, message = "Invalid equipment uuid")
            return@launch
        }

        if (new) updateState { it.copy(item = EquipmentItem(equipment = Equipment(uuid = uuid)), editing = true, new = true) }

        combine(
            flow = authenticationUseCases.observeCurrentAccount(),
            flow2 = ClientFlags.flow,
            flow3 = equipmentUseCases.observeEquipmentMine(uuid = uuid)
        ) { account, flags, mine -> Triple(first = account, second = flags, third = mine) }.observe(id = "current_account") { [account, flags, mine] ->
            val scope = if (mine) PermissionScope.MINE else PermissionScope.ALL
            val writable = when {
                new -> account?.hasPermission(permissionType = PermissionType.EQUIPMENT, action = PermissionAction.CREATE)
                else -> account?.hasPermission(permissionType = PermissionType.EQUIPMENT, action = PermissionAction.EDIT, scope = scope)
            } ?: false
            val buildingLinks = account.linkPermissions(enabled = flags.buildingEquipments, linked = PermissionType.BUILDING, owner = PermissionType.BUILDING, action = PermissionAction.LINK, mine = true)
            val userLinks = account.linkPermissions(enabled = flags.equipmentUsers, linked = PermissionType.USER, owner = PermissionType.EQUIPMENT, action = PermissionAction.LINK_USER)
            updateState { it.copy(writable = writable, mine = mine, buildingLinks = buildingLinks, userLinks = userLinks) }
        }
        buildingUseCases.observeLinkableBuildings().observe(id = "linkable_buildings") { buildings ->
            val uuids = buildings.map { it.uuid }.toImmutableSet()
            updateState { it.copy(linkableBuildingUuids = uuids) }
        }
        equipmentUseCases.observeEquipment(uuid = uuid).observe(id = "equipment") { equipment ->
            updateState { if (it.editing) it.copy(storedEquipment = equipment) else it.copy(item = equipment?.let { stored -> EquipmentItem(equipment = stored) }, storedEquipment = equipment) }
        }
        buildingEquipmentUseCases.observeBuildingsOfEquipment(equipmentUuid = uuid).observe(id = "buildings") { buildings ->
            val stored = buildings.map { Link(uuid = it.uuid, name = it.name) }.toImmutableList()
            updateState { it.copy(storedBuildings = stored, buildings = if (it.editing) it.buildings else stored) }
        }
        equipmentUserUseCases.observeUsersOfEquipment(equipmentUuid = uuid).observe(id = "users") { users ->
            val stored = users.map { Link(uuid = it.uuid, name = it.name) }.toImmutableList()
            updateState { it.copy(storedUsers = stored, users = if (it.editing) it.users else stored) }
        }

        Telemetry.info(tag = TAG, message = "Setup complete")
    }

    override fun reducer(state: EquipmentDetailScreenState, action: EquipmentDetailScreenAction) {
        super.reducer(state = state, action = action)
        when (action) {
            is EquipmentDetailScreenAction.ChangeName -> updateState { it.edited { equipment -> equipment.copy(name = action.name) } }
            is EquipmentDetailScreenAction.ChangeDescription -> updateState { it.edited { equipment -> equipment.copy(description = action.description) } }
            is EquipmentDetailScreenAction.ChangeStatus -> updateState { it.edited { equipment -> equipment.copy(status = action.status) } }
            is EquipmentDetailScreenAction.RemoveBuilding -> if (action.buildingUuid in state.linkableBuildingUuids) updateState { current ->
                current.copy(buildings = current.buildings.filter { it.uuid != action.buildingUuid }.toImmutableList())
            }

            is EquipmentDetailScreenAction.SetBuildings -> updateState { current ->
                val locked = current.buildings.filter { it.uuid !in current.linkableBuildingUuids }
                current.copy(buildings = (locked + action.buildings.filter { it.uuid in current.linkableBuildingUuids }).toImmutableList())
            }

            is EquipmentDetailScreenAction.RemoveUser -> updateState { current ->
                current.copy(users = current.users.filter { it.uuid != action.userUuid }.toImmutableList())
            }

            is EquipmentDetailScreenAction.SetUsers -> updateState { it.copy(users = action.users) }
            EquipmentDetailScreenAction.Edit -> updateState { it.copy(editing = true) }
            EquipmentDetailScreenAction.Save -> save(state = state)
            EquipmentDetailScreenAction.Cancel -> cancel(state = state)
            EquipmentDetailScreenAction.Delete -> delete(state = state)
            EquipmentDetailScreenAction.Restore -> restore(state = state)
        }
    }

    /**
     * Saves the edited equipment when it differs from the stored one, then saves its building equipments and equipment users, and stops editing it.
     *
     * @param state Equipment Detail Screen state at the time the save was requested.
     * @return The [Job] representing this execution.
     */
    private fun save(state: EquipmentDetailScreenState): Job = launch(id = "save") {
        val edited = state.item?.equipment ?: return@launch
        val stored = state.storedEquipment
        val modifiedAt = now()
        val equipment = when {
            stored != null && edited.copy(modifiedAt = stored.modifiedAt) == stored -> stored
            else -> edited.copy(modifiedAt = modifiedAt).also { equipmentUseCases.upsertEquipment(equipment = it) }
        }
        saveBuildings(state = state, modifiedAt = modifiedAt)
        saveUsers(state = state, modifiedAt = modifiedAt)
        updateState { it.copy(item = EquipmentItem(equipment = equipment), editing = false, new = false) }
    }

    /**
     * Upserts a building equipment for each building in [EquipmentDetailScreenState.buildings] and not in [EquipmentDetailScreenState.storedBuildings], and deletes it for each building in the latter and not in the former.
     *
     * @param state Equipment Detail Screen state at the time the save was requested.
     * @param modifiedAt The modification time of the building equipments.
     */
    private suspend fun saveBuildings(state: EquipmentDetailScreenState, modifiedAt: Instant) {
        val equipment = state.item?.equipment ?: return
        val changes = linkChanges(edited = state.buildings, stored = state.storedBuildings)
        changes.upserted.forEach { link ->
            buildingEquipmentUseCases.upsertBuildingEquipment(
                buildingEquipment = BuildingEquipment(modifiedAt = modifiedAt, buildingUuid = link.uuid, equipmentUuid = equipment.uuid)
            )
        }
        changes.removed.forEach { link ->
            buildingEquipmentUseCases.upsertBuildingEquipment(
                buildingEquipment = BuildingEquipment(modifiedAt = modifiedAt, deletedAt = modifiedAt, buildingUuid = link.uuid, equipmentUuid = equipment.uuid)
            )
        }
    }

    /**
     * Upserts an equipment user for each user in [EquipmentDetailScreenState.users] and not in [EquipmentDetailScreenState.storedUsers], and deletes it for each user in the latter and not in the former.
     *
     * @param state Equipment Detail Screen state at the time the save was requested.
     * @param modifiedAt The modification time of the equipment users.
     */
    private suspend fun saveUsers(state: EquipmentDetailScreenState, modifiedAt: Instant) {
        val equipment = state.item?.equipment ?: return
        val changes = linkChanges(edited = state.users, stored = state.storedUsers)
        changes.upserted.forEach { link ->
            equipmentUserUseCases.upsertEquipmentUser(
                equipmentUser = EquipmentUser(modifiedAt = modifiedAt, equipmentUuid = equipment.uuid, userUuid = link.uuid)
            )
        }
        changes.removed.forEach { link ->
            equipmentUserUseCases.upsertEquipmentUser(
                equipmentUser = EquipmentUser(modifiedAt = modifiedAt, deletedAt = modifiedAt, equipmentUuid = equipment.uuid, userUuid = link.uuid)
            )
        }
    }

    /**
     * Discards the edits, then reloads the stored equipment and its stored linked buildings and users and stops editing it, or leaves the screen when the equipment is new.
     *
     * @param state Equipment Detail Screen state at the time the cancel was requested.
     * @return The [Job] representing this execution.
     */
    private fun cancel(state: EquipmentDetailScreenState): Job = launch(id = "cancel") {
        if (state.new) {
            router.back()
            return@launch
        }
        val equipment = state.item?.let { equipmentUseCases.observeEquipment(uuid = it.equipment.uuid).firstOrNull() }
        updateState { it.copy(item = equipment?.let { stored -> EquipmentItem(equipment = stored) }, editing = false, buildings = it.storedBuildings, users = it.storedUsers) }
    }

    /**
     * Soft deletes the equipment by setting its deletion and modification times, then leaves the screen.
     *
     * @param state Equipment Detail Screen state at the time the delete was requested.
     * @return The [Job] representing this execution.
     */
    private fun delete(state: EquipmentDetailScreenState): Job = launch(id = "delete") {
        val now = now()
        val equipment = state.item?.equipment?.copy(deletedAt = now, modifiedAt = now)
        equipment?.let { equipmentUseCases.upsertEquipment(equipment = it) }
        router.back()
    }

    /**
     * Clears the deletion of the equipment, so it is active again, and keeps viewing it.
     *
     * @param state Equipment Detail Screen state at the time the restore was requested.
     * @return The [Job] representing this execution.
     */
    private fun restore(state: EquipmentDetailScreenState): Job = launch(id = "restore") {
        val equipment = state.item?.equipment?.copy(deletedAt = null, modifiedAt = now()) ?: return@launch
        equipmentUseCases.upsertEquipment(equipment = equipment)
        updateState { it.copy(item = EquipmentItem(equipment = equipment)) }
    }

    /**
     * Applies an edit to the equipment of this state.
     *
     * @param edit Returns the edited equipment.
     * @return This state with the edited equipment, or unchanged when it has no equipment.
     */
    private fun EquipmentDetailScreenState.edited(edit: (Equipment) -> Equipment): EquipmentDetailScreenState = copy(item = item?.let { it.copy(equipment = edit(it.equipment)) })

    companion object {
        private const val TAG = "EquipmentDetailScreenStore"
    }
}
