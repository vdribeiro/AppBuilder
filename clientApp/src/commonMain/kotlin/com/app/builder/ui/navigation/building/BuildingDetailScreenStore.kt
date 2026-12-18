package com.app.builder.ui.navigation.building

import kotlin.time.Instant
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.firstOrNull
import com.app.builder.core.config.ClientFlags
import com.app.builder.core.devicelocation.DeviceLocation
import com.app.builder.core.devicelocation.getLastKnownLocation
import com.app.builder.core.locale.now
import com.app.builder.core.location.isLatitude
import com.app.builder.core.location.isLongitude
import com.app.builder.core.location.roundedCoordinate
import com.app.builder.core.security.toUuid
import com.app.builder.core.telemetry.Telemetry
import com.app.builder.domain.building.Building
import com.app.builder.domain.buildingequipment.BuildingEquipment
import com.app.builder.domain.buildingmaterial.BuildingMaterial
import com.app.builder.domain.buildinguser.BuildingUser
import com.app.builder.domain.gateway.authentication.AuthenticationUseCases
import com.app.builder.domain.gateway.building.BuildingUseCases
import com.app.builder.domain.gateway.buildingequipment.BuildingEquipmentUseCases
import com.app.builder.domain.gateway.buildingmaterial.BuildingMaterialUseCases
import com.app.builder.domain.gateway.buildinguser.BuildingUserUseCases
import com.app.builder.domain.permission.PermissionAction
import com.app.builder.domain.permission.PermissionScope
import com.app.builder.domain.permission.PermissionType
import com.app.builder.ui.component.link.Link
import com.app.builder.ui.component.link.linkChanges
import com.app.builder.ui.component.link.linkPermissions
import com.app.builder.ui.feature.building.BuildingItem
import com.app.builder.ui.navigation.Router
import com.app.builder.ui.store.Store

/**
 * Store backing the Building Detail Screen, observing the building and its linked equipments, materials and users while viewing it, and applying, saving and discarding edits while editing it.
 *
 * @param state Initial Building Detail Screen state.
 * @property router The router used for navigation.
 * @property buildingUseCases Use cases used to observe and save the building.
 * @property buildingEquipmentUseCases Use cases used to observe and save the building equipments of the building.
 * @property buildingMaterialUseCases Use cases used to observe and save the building materials of the building.
 * @property buildingUserUseCases Use cases used to observe and save the building users of the building.
 * @property authenticationUseCases Use cases used to observe the current account.
 * @property buildingUuid UUID of the building being displayed.
 * @property new Whether the building is new and not stored yet, starting it in edit mode.
 * @property lastKnownLocation Returns the last known location of this device, or `null` when there is none.
 */
class BuildingDetailScreenStore(
    state: BuildingDetailScreenState,
    private val router: Router,
    private val buildingUseCases: BuildingUseCases,
    private val buildingEquipmentUseCases: BuildingEquipmentUseCases,
    private val buildingMaterialUseCases: BuildingMaterialUseCases,
    private val buildingUserUseCases: BuildingUserUseCases,
    private val authenticationUseCases: AuthenticationUseCases,
    private val buildingUuid: String,
    private val new: Boolean = false,
    private val lastKnownLocation: suspend () -> DeviceLocation? = ::getLastKnownLocation
): Store<BuildingDetailScreenState, BuildingDetailScreenAction>(initialState = state) {
    init {
        setup()
    }

    /**
     * Starts a [new] building in edit mode, then observes what the current account can do with the building and its links, and the building with [buildingUuid] and its linked equipments, materials and users, ignoring their changes while they're being edited.
     *
     * @return The [Job] representing this execution.
     */
    private fun setup(): Job = launch(id = "setup") {
        Telemetry.info(tag = TAG, message = "Setup")

        val uuid = buildingUuid.toUuid() ?: run {
            Telemetry.info(tag = TAG, message = "Invalid building uuid")
            return@launch
        }

        if (new) updateState { it.showing(building = Building(uuid = uuid)).copy(editing = true, new = true) }

        combine(
            flow = authenticationUseCases.observeCurrentAccount(),
            flow2 = ClientFlags.flow,
            flow3 = buildingUseCases.observeBuildingMine(uuid = uuid)
        ) { account, flags, mine -> Triple(first = account, second = flags, third = mine) }.observe(id = "current_account") { [account, flags, mine] ->
            val scope = if (mine) PermissionScope.MINE else PermissionScope.ALL
            val writable = when {
                new -> account?.hasPermission(permissionType = PermissionType.BUILDING, action = PermissionAction.CREATE)
                else -> account?.hasPermission(permissionType = PermissionType.BUILDING, action = PermissionAction.EDIT, scope = scope)
            } ?: false
            val equipmentLinks = account.linkPermissions(enabled = flags.buildingEquipments, linked = PermissionType.EQUIPMENT, owner = PermissionType.BUILDING, action = PermissionAction.LINK, mine = mine)
            val materialLinks = account.linkPermissions(enabled = flags.buildingMaterials, linked = PermissionType.MATERIAL, owner = PermissionType.BUILDING, action = PermissionAction.LINK, mine = mine)
            val userLinks = account.linkPermissions(enabled = flags.buildingUsers, linked = PermissionType.USER, owner = PermissionType.BUILDING, action = PermissionAction.LINK_USER)
            updateState { it.copy(writable = writable, mine = mine, equipmentLinks = equipmentLinks, materialLinks = materialLinks, userLinks = userLinks) }
        }
        buildingUseCases.observeBuilding(uuid = uuid).observe(id = "building") { building ->
            updateState { if (it.editing) it.copy(storedBuilding = building) else it.showing(building = building).copy(storedBuilding = building) }
        }
        buildingEquipmentUseCases.observeEquipmentsInBuilding(buildingUuid = uuid).observe(id = "equipments") { equipments ->
            val stored = equipments.map { Link(uuid = it.uuid, name = it.name) }.toImmutableList()
            updateState { it.copy(storedEquipments = stored, equipments = if (it.editing) it.equipments else stored) }
        }
        buildingMaterialUseCases.observeMaterialsInBuilding(buildingUuid = uuid).observe(id = "materials") { materials ->
            val stored = materials.map { Link(uuid = it.material.uuid, name = it.material.name, quantity = it.quantity.toString()) }.toImmutableList()
            updateState { it.copy(storedMaterials = stored, materials = if (it.editing) it.materials else stored) }
        }
        buildingUserUseCases.observeUsersInBuilding(buildingUuid = uuid).observe(id = "users") { users ->
            val stored = users.map { Link(uuid = it.uuid, name = it.name) }.toImmutableList()
            updateState { it.copy(storedUsers = stored, users = if (it.editing) it.users else stored) }
        }

        Telemetry.info(tag = TAG, message = "Setup complete")
    }

    override fun reducer(state: BuildingDetailScreenState, action: BuildingDetailScreenAction) {
        super.reducer(state = state, action = action)
        when (action) {
            is BuildingDetailScreenAction.ChangeName -> updateState { it.edited { building -> building.copy(name = action.name) } }
            is BuildingDetailScreenAction.ChangeDescription -> updateState { it.edited { building -> building.copy(description = action.description) } }
            is BuildingDetailScreenAction.ChangeAddress -> updateState { it.edited { building -> building.copy(address = action.address) } }
            is BuildingDetailScreenAction.ChangeLatitude -> updateState { it.copy(item = it.item?.withCoordinates(latitude = action.latitude)) }
            is BuildingDetailScreenAction.ChangeLongitude -> updateState { it.copy(item = it.item?.withCoordinates(longitude = action.longitude)) }
            BuildingDetailScreenAction.UseLocation -> useLocation()
            BuildingDetailScreenAction.LocationPermissionDenied -> updateState { it.copy(message = "device_location_permission_denied") }
            BuildingDetailScreenAction.DismissMessage -> updateState { it.copy(message = null) }
            is BuildingDetailScreenAction.SetEquipments -> updateState { it.copy(equipments = action.equipments) }
            is BuildingDetailScreenAction.RemoveEquipment -> updateState { current ->
                current.copy(equipments = current.equipments.filter { it.uuid != action.equipmentUuid }.toImmutableList())
            }

            is BuildingDetailScreenAction.SetMaterials -> updateState { current ->
                val links = current.materials.associateBy { it.uuid }
                current.copy(materials = action.materials.map { links[it.uuid] ?: it.copy(quantity = "1") }.toImmutableList())
            }

            is BuildingDetailScreenAction.RemoveMaterial -> updateState { current ->
                current.copy(materials = current.materials.filter { it.uuid != action.materialUuid }.toImmutableList())
            }

            is BuildingDetailScreenAction.ChangeMaterialQuantity -> updateState { current ->
                current.copy(materials = current.materials.map { if (it.uuid == action.materialUuid) it.copy(quantity = action.quantity) else it }.toImmutableList())
            }

            is BuildingDetailScreenAction.SetUsers -> updateState { it.copy(users = action.users) }
            is BuildingDetailScreenAction.RemoveUser -> updateState { current ->
                current.copy(users = current.users.filter { it.uuid != action.userUuid }.toImmutableList())
            }

            BuildingDetailScreenAction.Edit -> updateState { it.copy(editing = true) }
            BuildingDetailScreenAction.Save -> save(state = state)
            BuildingDetailScreenAction.Cancel -> cancel(state = state)
            BuildingDetailScreenAction.Delete -> delete(state = state)
            BuildingDetailScreenAction.Restore -> restore(state = state)
        }
    }

    /**
     * Saves the edited building with the typed coordinates when it differs from the stored one, then saves its building equipments, building materials and building users, and stops editing it, unless a coordinate or a quantity is invalid.
     *
     * @param state Building Detail Screen state at the time the save was requested.
     * @return The [Job] representing this execution.
     */
    private fun save(state: BuildingDetailScreenState): Job = launch(id = "save") {
        if (state.item?.latitudeError == true || state.item?.longitudeError == true || state.materials.any { it.quantityError }) return@launch
        val edited = state.item?.let {
            it.building.copy(
                latitude = it.latitude.toDoubleOrNull(),
                longitude = it.longitude.toDoubleOrNull()
            )
        } ?: return@launch
        val stored = state.storedBuilding
        val modifiedAt = now()
        val building = when {
            stored != null && edited.copy(modifiedAt = stored.modifiedAt) == stored -> stored
            else -> edited.copy(modifiedAt = modifiedAt).also { buildingUseCases.upsertBuilding(building = it) }
        }
        saveEquipments(state = state, modifiedAt = modifiedAt)
        saveMaterials(state = state, modifiedAt = modifiedAt)
        saveUsers(state = state, modifiedAt = modifiedAt)
        updateState { it.showing(building = building).copy(editing = false, new = false) }
    }

    /**
     * Upserts a building equipment for each equipment in [BuildingDetailScreenState.equipments] and not in [BuildingDetailScreenState.storedEquipments], and deletes it for each equipment in the latter and not in the former.
     *
     * @param state Building Detail Screen state at the time the save was requested.
     * @param modifiedAt The modification time of the building equipments.
     */
    private suspend fun saveEquipments(state: BuildingDetailScreenState, modifiedAt: Instant) {
        val building = state.item?.building ?: return
        val changes = linkChanges(edited = state.equipments, stored = state.storedEquipments)
        changes.upserted.forEach { link ->
            buildingEquipmentUseCases.upsertBuildingEquipment(
                buildingEquipment = BuildingEquipment(modifiedAt = modifiedAt, buildingUuid = building.uuid, equipmentUuid = link.uuid)
            )
        }
        changes.removed.forEach { link ->
            buildingEquipmentUseCases.upsertBuildingEquipment(
                buildingEquipment = BuildingEquipment(modifiedAt = modifiedAt, deletedAt = modifiedAt, buildingUuid = building.uuid, equipmentUuid = link.uuid)
            )
        }
    }

    /**
     * Upserts a building material for each material in [BuildingDetailScreenState.materials] that is not in [BuildingDetailScreenState.storedMaterials] or has another quantity there, and deletes it for each material in the latter and not in the former.
     *
     * @param state Building Detail Screen state at the time the save was requested.
     * @param modifiedAt The modification time of the building materials.
     */
    private suspend fun saveMaterials(state: BuildingDetailScreenState, modifiedAt: Instant) {
        val building = state.item?.building ?: return
        val changes = linkChanges(edited = state.materials, stored = state.storedMaterials)
        changes.upserted.forEach { link ->
            val quantity = link.quantity?.toIntOrNull() ?: return@forEach
            buildingMaterialUseCases.upsertBuildingMaterial(
                buildingMaterial = BuildingMaterial(modifiedAt = modifiedAt, buildingUuid = building.uuid, materialUuid = link.uuid, quantity = quantity)
            )
        }
        changes.removed.forEach { link ->
            val quantity = link.quantity?.toIntOrNull() ?: return@forEach
            buildingMaterialUseCases.upsertBuildingMaterial(
                buildingMaterial = BuildingMaterial(modifiedAt = modifiedAt, deletedAt = modifiedAt, buildingUuid = building.uuid, materialUuid = link.uuid, quantity = quantity)
            )
        }
    }

    /**
     * Upserts a building user for each user in [BuildingDetailScreenState.users] and not in [BuildingDetailScreenState.storedUsers], and deletes it for each user in the latter and not in the former.
     *
     * @param state Building Detail Screen state at the time the save was requested.
     * @param modifiedAt The modification time of the building users.
     */
    private suspend fun saveUsers(state: BuildingDetailScreenState, modifiedAt: Instant) {
        val building = state.item?.building ?: return
        val changes = linkChanges(edited = state.users, stored = state.storedUsers)
        changes.upserted.forEach { link ->
            buildingUserUseCases.upsertBuildingUser(
                buildingUser = BuildingUser(modifiedAt = modifiedAt, buildingUuid = building.uuid, userUuid = link.uuid)
            )
        }
        changes.removed.forEach { link ->
            buildingUserUseCases.upsertBuildingUser(
                buildingUser = BuildingUser(modifiedAt = modifiedAt, deletedAt = modifiedAt, buildingUuid = building.uuid, userUuid = link.uuid)
            )
        }
    }

    /**
     * Discards the edits, then reloads the stored building and its stored linked equipments, materials and users and stops editing it, or leaves the screen when the building is new.
     *
     * @param state Building Detail Screen state at the time the cancel was requested.
     * @return The [Job] representing this execution.
     */
    private fun cancel(state: BuildingDetailScreenState): Job = launch(id = "cancel") {
        if (state.new) {
            router.back()
            return@launch
        }
        val building = state.item?.let { buildingUseCases.observeBuilding(uuid = it.building.uuid).firstOrNull() }
        updateState { it.showing(building = building).copy(editing = false, equipments = it.storedEquipments, materials = it.storedMaterials, users = it.storedUsers) }
    }

    /**
     * Soft deletes the building by setting its deletion and modification times, then leaves the screen.
     *
     * @param state Building Detail Screen state at the time the delete was requested.
     * @return The [Job] representing this execution.
     */
    private fun delete(state: BuildingDetailScreenState): Job = launch(id = "delete") {
        val now = now()
        val building = state.item?.building?.copy(deletedAt = now, modifiedAt = now)
        building?.let { buildingUseCases.upsertBuilding(building = it) }
        router.back()
    }

    /**
     * Clears the deletion of the building, so it is active again, and keeps viewing it.
     *
     * @param state Building Detail Screen state at the time the restore was requested.
     * @return The [Job] representing this execution.
     */
    private fun restore(state: BuildingDetailScreenState): Job = launch(id = "restore") {
        val building = state.item?.building?.copy(deletedAt = null, modifiedAt = now()) ?: return@launch
        buildingUseCases.upsertBuilding(building = building)
        updateState { it.showing(building = building) }
    }

    /**
     * Shows [building], with its coordinates as text.
     *
     * @param building The building to show.
     * @return This state showing [building].
     */
    private fun BuildingDetailScreenState.showing(building: Building?): BuildingDetailScreenState = copy(
        item = building?.let {
            BuildingItem(building = it).withCoordinates(latitude = it.latitude?.toString().orEmpty(), longitude = it.longitude?.toString().orEmpty())
        }
    )

    /**
     * Sets the typed coordinates of this item and whether each one is invalid.
     * A coordinate is invalid when it is not a number within its limit, ±90 for the latitude and ±180 for the longitude, or when it is missing while the other one is set.
     *
     * @param latitude The latitude as typed.
     * @param longitude The longitude as typed.
     * @return This item with both coordinates and their errors.
     */
    private fun BuildingItem.withCoordinates(latitude: String = this.latitude, longitude: String = this.longitude): BuildingItem = copy(
        latitude = latitude,
        longitude = longitude,
        latitudeError = !(latitude.isBlank() || latitude.toDoubleOrNull()?.isLatitude() == true) || (latitude.isBlank() && longitude.isNotBlank()),
        longitudeError = !(longitude.isBlank() || longitude.toDoubleOrNull()?.isLongitude() == true) || (longitude.isBlank() && latitude.isNotBlank())
    )

    /**
     * Applies an edit to the building of this state.
     *
     * @param edit Returns the edited building.
     * @return This state with the edited building, or unchanged when it has no building.
     */
    private fun BuildingDetailScreenState.edited(edit: (Building) -> Building): BuildingDetailScreenState = copy(item = item?.let { it.copy(building = edit(it.building)) })

    /**
     * Fills both coordinates with the last known location of this device, or shows a message when there is none.
     *
     * @return The [Job] representing this execution.
     */
    private fun useLocation(): Job = launch(id = "useLocation") {
        val location = lastKnownLocation() ?: run {
            updateState { it.copy(message = "device_location_unavailable") }
            return@launch
        }
        updateState { it.copy(item = it.item?.withCoordinates(latitude = location.latitude.roundedCoordinate().toString(), longitude = location.longitude.roundedCoordinate().toString())) }
    }

    companion object {
        private const val TAG = "BuildingDetailScreenStore"
    }
}
