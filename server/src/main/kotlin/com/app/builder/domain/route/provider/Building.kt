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
import com.app.builder.core.location.isLatitude
import com.app.builder.core.location.isLongitude
import com.app.builder.core.security.toUuid
import com.app.builder.core.telemetry.Telemetry
import com.app.builder.data.http.Query
import com.app.builder.data.http.URL
import com.app.builder.data.serializer.encode
import com.app.builder.domain.EntityType
import com.app.builder.domain.building.Building
import com.app.builder.domain.permission.PermissionAction
import com.app.builder.domain.permission.PermissionScope
import com.app.builder.domain.permission.PermissionService
import com.app.builder.domain.permission.PermissionType
import com.app.builder.domain.permission.scope
import com.app.builder.domain.permission.writeAction
import com.app.builder.domain.registry.Registry
import com.app.builder.domain.route.getAccess
import com.app.builder.domain.route.getOrRespond
import com.app.builder.domain.route.getParameters
import com.app.builder.domain.route.getQueryMap
import com.app.builder.domain.route.getReadScope
import com.app.builder.domain.route.getStored
import com.app.builder.domain.route.getUserUuid
import com.app.builder.domain.route.receive
import com.app.builder.domain.route.respondSafely
import com.app.builder.domain.route.sameAs
import com.app.builder.domain.route.saveNotification
import com.app.builder.domain.route.toRegistry
import com.app.builder.domain.route.validateBuildingPermission
import com.app.builder.domain.route.validateLastSync
import com.app.builder.domain.route.validateRegistryHeaders
import com.app.builder.domain.route.validateTime
import com.app.builder.domain.usecase.building.BuildingUseCases
import com.app.builder.domain.usecase.notification.NotificationsUseCases
import com.app.builder.domain.usecase.registry.RegistryUseCases

/**
 * Configures the building routing endpoints for the server.
 * This function sets up the HTTP routes for managing buildings.
 * It delegates the core building business logic to the provided [BuildingUseCases].
 *
 * @param permissionService The permission service.
 * @param buildingUseCases The collection of use cases handling building logic.
 * @param registryUseCases The registry use cases used to record request telemetry.
 * @param notificationsUseCases The use cases saving a notification about every written entity.
 */
fun Route.buildingRoutes(
    permissionService: PermissionService,
    buildingUseCases: BuildingUseCases,
    registryUseCases: RegistryUseCases,
    notificationsUseCases: NotificationsUseCases
) {
    authenticate {
        route(path = URL.Buildings.path) {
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

                val buildings = call.getOrRespond(
                    outcome = buildingUseCases.getBuildings(userUuid = userUuid.takeIf { scope == PermissionScope.MINE }, lastSyncUtc = lastSyncUtc, cursorUtc = cursorUtc, cursorUuid = cursorUuid, pageSize = pageSize),
                    error = "Error getting buildings"
                ) ?: return@get
                call.respondSafely(status = HttpStatusCode.OK, message = buildings)
                Telemetry.info(tag = TAG, message = "Fetched ${buildings.size} buildings")
            }

            get(path = "/{uuid}") {
                if (!call.validateTime()) return@get

                val uuid = call.getParameters()["uuid"]?.toUuid() ?: run {
                    call.respondSafely(status = HttpStatusCode.BadRequest, message = "Invalid building uuid")
                    return@get
                }
                if (!call.validateBuildingPermission(permissionService = permissionService, buildingUseCases = buildingUseCases, buildingUuid = uuid, action = PermissionAction.READ)) return@get

                val building = call.getOrRespond(
                    outcome = buildingUseCases.getBuilding(uuid = uuid),
                    notFound = "Building not found",
                    error = "Error getting building"
                ) ?: return@get
                call.respondSafely(status = HttpStatusCode.OK, message = building)
                Telemetry.info(tag = TAG, message = "Fetched building $uuid")
            }

            post {
                if (!call.validateRegistryHeaders()) return@post
                if (!call.validateTime()) return@post
                val userUuid = call.getUserUuid() ?: return@post
                val access = call.getAccess(permissionService = permissionService) ?: return@post
                val building = call.receive<Building>() ?: return@post
                val stored = call.getStored(outcome = buildingUseCases.getBuilding(uuid = building.uuid), error = "Error getting building ${building.uuid}") { return@post }
                val action = writeAction(
                    permissionType = PermissionType.BUILDING,
                    stored = stored != null,
                    unchanged = stored?.sameAs(other = building) == true,
                    storedDeleted = stored?.deletedAt != null,
                    deleted = building.deletedAt != null
                )
                if (!call.validateBuildingPermission(permissionService = permissionService, buildingUseCases = buildingUseCases, buildingUuid = building.uuid, action = action)) return@post
                val latitude = building.latitude
                val longitude = building.longitude
                val validCoordinates = when {
                    latitude == null && longitude == null -> true
                    latitude == null || longitude == null -> false
                    else -> latitude.isLatitude() && longitude.isLongitude()
                }
                if (!validCoordinates) {
                    call.respondSafely(status = HttpStatusCode.BadRequest, message = "Invalid building coordinates")
                    return@post
                }

                call.getOrRespond(
                    outcome = buildingUseCases.upsertBuilding(
                        building = building,
                        // A new building is linked to the user that creates it when that user only reads its own buildings
                        linkedUserUuid = userUuid.takeIf {
                            stored == null && access.permissions.scope(
                                permissionType = PermissionType.BUILDING,
                                action = PermissionAction.READ
                            ) == PermissionScope.MINE
                        }
                    ),
                    error = "Error upserting building"
                ) ?: return@post

                call.respondSafely(status = HttpStatusCode.OK, message = building)
                Telemetry.info(tag = TAG, message = "Upserted building ${building.uuid} for user $userUuid")

                call.saveNotification(
                    notificationsUseCases = notificationsUseCases,
                    entityType = EntityType.BUILDING,
                    entityUuid = building.uuid
                )

                call.toRegistry(
                    entityType = EntityType.BUILDING,
                    entityUuid = building.uuid,
                    payload = encode(value = building),
                    change = Registry.Change.of(
                        stored = stored != null,
                        storedDeleted = stored?.deletedAt != null,
                        deleted = building.deletedAt != null
                    )
                )?.let { registryUseCases.upsertRegistry(registry = it) }
            }
        }
    }
}

private const val TAG = "BuildingRoute"