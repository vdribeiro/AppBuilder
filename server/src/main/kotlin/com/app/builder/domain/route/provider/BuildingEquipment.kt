package com.app.builder.domain.route.provider

import kotlin.time.Instant
import io.ktor.http.HttpStatusCode
import io.ktor.server.auth.authenticate
import io.ktor.server.routing.Route
import io.ktor.server.routing.get
import io.ktor.server.routing.post
import io.ktor.server.routing.route
import com.app.builder.core.config.ServerConfigs
import com.app.builder.core.locale.UNIX_EPOCH
import com.app.builder.core.locale.toInstant
import com.app.builder.core.security.toUuid
import com.app.builder.core.telemetry.Telemetry
import com.app.builder.data.http.Query
import com.app.builder.data.http.URL
import com.app.builder.data.serializer.encode
import com.app.builder.domain.EntityType
import com.app.builder.domain.buildingequipment.BuildingEquipment
import com.app.builder.domain.permission.PermissionAction
import com.app.builder.domain.permission.PermissionScope
import com.app.builder.domain.permission.PermissionService
import com.app.builder.domain.permission.PermissionType
import com.app.builder.domain.registry.Registry
import com.app.builder.domain.route.getOrRespond
import com.app.builder.domain.route.getParameters
import com.app.builder.domain.route.getQueryMap
import com.app.builder.domain.route.getReadScope
import com.app.builder.domain.route.getStored
import com.app.builder.domain.route.getUserUuid
import com.app.builder.domain.route.receive
import com.app.builder.domain.route.respondSafely
import com.app.builder.domain.route.saveNotification
import com.app.builder.domain.route.toRegistry
import com.app.builder.domain.route.validateBuildingPermission
import com.app.builder.domain.route.validateEquipmentPermission
import com.app.builder.domain.route.validateLastSync
import com.app.builder.domain.route.validateRegistryHeaders
import com.app.builder.domain.route.validateTime
import com.app.builder.domain.usecase.building.BuildingUseCases
import com.app.builder.domain.usecase.buildingequipment.BuildingEquipmentUseCases
import com.app.builder.domain.usecase.equipment.EquipmentUseCases
import com.app.builder.domain.usecase.notification.NotificationsUseCases
import com.app.builder.domain.usecase.registry.RegistryUseCases

/**
 * Configures the building equipment routing endpoints for the server.
 * This function sets up the HTTP routes for managing building equipments.
 * It delegates the core building equipment business logic to the provided [BuildingEquipmentUseCases].
 *
 * @param permissionService The permission service.
 * @param buildingEquipmentUseCases The collection of use cases handling building equipment logic.
 * @param buildingUseCases The use cases used to check whether a building is linked to the user.
 * @param equipmentUseCases The use cases used to check whether an equipment is linked to the user.
 * @param registryUseCases The registry use cases used to record request telemetry.
 * @param notificationsUseCases The use cases saving a notification about every written entity.
 */
fun Route.buildingEquipmentRoutes(
    permissionService: PermissionService,
    buildingEquipmentUseCases: BuildingEquipmentUseCases,
    buildingUseCases: BuildingUseCases,
    equipmentUseCases: EquipmentUseCases,
    registryUseCases: RegistryUseCases,
    notificationsUseCases: NotificationsUseCases
) {
    authenticate {
        route(path = URL.BuildingEquipments.path) {
            get {
                if (!call.validateTime()) return@get
                val userUuid = call.getUserUuid() ?: return@get
                val scope = call.getReadScope(permissionService = permissionService, permissionType = PermissionType.BUILDING) ?: return@get

                val queryMap = call.getQueryMap()
                val lastSyncUtc = queryMap[Query.LastSyncUtc.parameter]?.toInstant() ?: Instant.UNIX_EPOCH
                if (!call.validateLastSync(lastSyncUtc = lastSyncUtc)) return@get
                val cursorUtc = queryMap[Query.CursorUtc.parameter]?.toInstant()
                val cursorUuid = queryMap[Query.CursorUuid.parameter]?.toUuid()
                val pageSize = queryMap[Query.PageSize.parameter]?.toIntOrNull() ?: ServerConfigs.value.pageSize

                val buildingEquipments = call.getOrRespond(
                    outcome = buildingEquipmentUseCases.getBuildingEquipments(userUuid = userUuid.takeIf { scope == PermissionScope.MINE }, lastSyncUtc = lastSyncUtc, cursorUtc = cursorUtc, cursorUuid = cursorUuid, pageSize = pageSize),
                    error = "Error getting building equipments"
                ) ?: return@get
                call.respondSafely(status = HttpStatusCode.OK, message = buildingEquipments)
                Telemetry.info(tag = TAG, message = "Fetched ${buildingEquipments.size} building equipments")
            }

            get(path = "/{uuid}") {
                if (!call.validateTime()) return@get

                val uuid = call.getParameters()["uuid"]?.toUuid() ?: run {
                    call.respondSafely(status = HttpStatusCode.BadRequest, message = "Invalid building equipment uuid")
                    return@get
                }

                val buildingEquipment = call.getOrRespond(
                    outcome = buildingEquipmentUseCases.getBuildingEquipment(uuid = uuid),
                    notFound = "Building equipment link not found",
                    error = "Error getting building equipment"
                ) ?: return@get
                if (!call.validateBuildingPermission(permissionService = permissionService, buildingUseCases = buildingUseCases, buildingUuid = buildingEquipment.buildingUuid, action = PermissionAction.READ)) return@get

                call.respondSafely(status = HttpStatusCode.OK, message = buildingEquipment)
                Telemetry.info(tag = TAG, message = "Fetched building equipment $uuid")
            }

            post {
                if (!call.validateRegistryHeaders()) return@post
                if (!call.validateTime()) return@post
                val userUuid = call.getUserUuid() ?: return@post
                val buildingEquipment = call.receive<BuildingEquipment>() ?: return@post
                // Linking takes the link action on the building and reading the equipment
                if (!call.validateBuildingPermission(permissionService = permissionService, buildingUseCases = buildingUseCases, buildingUuid = buildingEquipment.buildingUuid, action = PermissionAction.LINK)) return@post
                if (!call.validateEquipmentPermission(permissionService = permissionService, equipmentUseCases = equipmentUseCases, equipmentUuid = buildingEquipment.equipmentUuid, action = PermissionAction.READ)) return@post

                val stored = call.getStored(outcome = buildingEquipmentUseCases.getBuildingEquipment(uuid = buildingEquipment.uuid), error = "Error getting building equipment ${buildingEquipment.uuid}") { return@post }
                call.getOrRespond(outcome = buildingEquipmentUseCases.upsertBuildingEquipment(buildingEquipment = buildingEquipment), error = "Error upserting building equipment") ?: return@post

                call.respondSafely(status = HttpStatusCode.OK, message = buildingEquipment)
                Telemetry.info(tag = TAG, message = "Upserted building equipment ${buildingEquipment.uuid} for user $userUuid")

                call.saveNotification(
                    notificationsUseCases = notificationsUseCases,
                    entityType = EntityType.BUILDING_EQUIPMENT,
                    entityUuid = buildingEquipment.uuid
                )

                call.toRegistry(
                    entityType = EntityType.BUILDING_EQUIPMENT,
                    entityUuid = buildingEquipment.uuid,
                    payload = encode(value = buildingEquipment),
                    change = Registry.Change.of(
                        stored = stored != null,
                        storedDeleted = stored?.deletedAt != null,
                        deleted = buildingEquipment.deletedAt != null
                    )
                )?.let { registryUseCases.upsertRegistry(registry = it) }
            }
        }
    }
}

private const val TAG = "BuildingEquipmentRoute"