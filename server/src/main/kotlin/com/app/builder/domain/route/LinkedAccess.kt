package com.app.builder.domain.route

import kotlin.uuid.Uuid
import io.ktor.server.application.ApplicationCall
import com.app.builder.domain.permission.PermissionAction
import com.app.builder.domain.permission.PermissionScope
import com.app.builder.domain.permission.PermissionService
import com.app.builder.domain.permission.PermissionType
import com.app.builder.domain.permission.scope
import com.app.builder.domain.usecase.building.BuildingUseCases
import com.app.builder.domain.usecase.equipment.EquipmentUseCases

/**
 * Checks if the user is granted an [action] on a building, and responds to the call with 403 when not.
 * When the action is granted only in [PermissionScope.MINE], the building must be linked to the user.
 *
 * @receiver [ApplicationCall] The context of the call.
 * @param permissionService The permission service.
 * @param buildingUseCases The use cases used to check whether a building is linked to the user.
 * @param buildingUuid The unique identifier of the building.
 * @param action The action to check.
 * @return `true` if the user is authorized, `false` otherwise.
 */
internal suspend fun ApplicationCall.validateBuildingPermission(
    permissionService: PermissionService,
    buildingUseCases: BuildingUseCases,
    buildingUuid: Uuid,
    action: PermissionAction
): Boolean {
    val userUuid = getUserUuid() ?: return false
    val access = getAccess(permissionService = permissionService) ?: return false
    val mine = access.permissions.scope(permissionType = PermissionType.BUILDING, action = action) == PermissionScope.MINE &&
            (getOrRespond(outcome = buildingUseCases.isBuildingOfUser(uuid = buildingUuid, userUuid = userUuid), error = "Error getting the buildings of user $userUuid") ?: return false)
    return validatePermission(permissionService = permissionService, permissionType = PermissionType.BUILDING, action = action, mine = mine)
}

/**
 * Checks if the user is granted an [action] on an equipment, and responds to the call with 403 when not.
 * When the action is granted only in [PermissionScope.MINE], the equipment must be linked to the user.
 *
 * @receiver [ApplicationCall] The context of the call.
 * @param permissionService The permission service.
 * @param equipmentUseCases The use cases used to check whether an equipment is linked to the user.
 * @param equipmentUuid The unique identifier of the equipment.
 * @param action The action to check.
 * @return `true` if the user is authorized, `false` otherwise.
 */
internal suspend fun ApplicationCall.validateEquipmentPermission(
    permissionService: PermissionService,
    equipmentUseCases: EquipmentUseCases,
    equipmentUuid: Uuid,
    action: PermissionAction
): Boolean {
    val userUuid = getUserUuid() ?: return false
    val access = getAccess(permissionService = permissionService) ?: return false
    val mine = access.permissions.scope(permissionType = PermissionType.EQUIPMENT, action = action) == PermissionScope.MINE &&
            (getOrRespond(outcome = equipmentUseCases.isEquipmentOfUser(uuid = equipmentUuid, userUuid = userUuid), error = "Error getting the equipments of user $userUuid") ?: return false)
    return validatePermission(permissionService = permissionService, permissionType = PermissionType.EQUIPMENT, action = action, mine = mine)
}
