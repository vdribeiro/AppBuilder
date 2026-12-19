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
import com.app.builder.domain.equipmentuser.EquipmentUser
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
import com.app.builder.domain.route.validateEquipmentPermission
import com.app.builder.domain.route.validateLastSync
import com.app.builder.domain.route.validatePermission
import com.app.builder.domain.route.validateRegistryHeaders
import com.app.builder.domain.route.validateTime
import com.app.builder.domain.usecase.equipment.EquipmentUseCases
import com.app.builder.domain.usecase.equipmentuser.EquipmentUserUseCases
import com.app.builder.domain.usecase.notification.NotificationsUseCases
import com.app.builder.domain.usecase.registry.RegistryUseCases

/**
 * Configures the equipment user routing endpoints for the server.
 * This function sets up the HTTP routes for managing equipment users.
 * It delegates the core equipment user business logic to the provided [EquipmentUserUseCases].
 *
 * @param permissionService The permission service.
 * @param equipmentUserUseCases The collection of use cases handling equipment user logic.
 * @param equipmentUseCases The use cases used to check whether an equipment is linked to the user.
 * @param registryUseCases The registry use cases used to record request telemetry.
 * @param notificationsUseCases The use cases saving a notification about every written entity.
 */
fun Route.equipmentUserRoutes(
    permissionService: PermissionService,
    equipmentUserUseCases: EquipmentUserUseCases,
    equipmentUseCases: EquipmentUseCases,
    registryUseCases: RegistryUseCases,
    notificationsUseCases: NotificationsUseCases
) {
    authenticate {
        route(path = URL.EquipmentUsers.path) {
            get {
                if (!call.validateTime()) return@get
                val userUuid = call.getUserUuid() ?: return@get
                val scope = call.getReadScope(permissionService = permissionService, permissionType = PermissionType.EQUIPMENT) ?: return@get

                val queryMap = call.getQueryMap()
                val lastSyncUtc = queryMap[Query.LastSyncUtc.parameter]?.toInstant() ?: Instant.UNIX_EPOCH
                if (!call.validateLastSync(lastSyncUtc = lastSyncUtc)) return@get
                val cursorUtc = queryMap[Query.CursorUtc.parameter]?.toInstant()
                val cursorUuid = queryMap[Query.CursorUuid.parameter]?.toUuid()
                val pageSize = queryMap[Query.PageSize.parameter]?.toIntOrNull() ?: ServerConfigs.value.pageSize

                val equipmentUsers = call.getOrRespond(
                    outcome = equipmentUserUseCases.getEquipmentUsers(userUuid = userUuid.takeIf { scope == PermissionScope.MINE }, lastSyncUtc = lastSyncUtc, cursorUtc = cursorUtc, cursorUuid = cursorUuid, pageSize = pageSize),
                    error = "Error getting equipment users"
                ) ?: return@get
                call.respondSafely(status = HttpStatusCode.OK, message = equipmentUsers)
                Telemetry.info(tag = TAG, message = "Fetched ${equipmentUsers.size} equipment users")
            }

            get(path = "/{uuid}") {
                if (!call.validateTime()) return@get

                val uuid = call.getParameters()["uuid"]?.toUuid() ?: run {
                    call.respondSafely(status = HttpStatusCode.BadRequest, message = "Invalid equipment user uuid")
                    return@get
                }

                val equipmentUser = call.getOrRespond(
                    outcome = equipmentUserUseCases.getEquipmentUser(uuid = uuid),
                    notFound = "Equipment user link not found",
                    error = "Error getting equipment user"
                ) ?: return@get
                if (!call.validateEquipmentPermission(permissionService = permissionService, equipmentUseCases = equipmentUseCases, equipmentUuid = equipmentUser.equipmentUuid, action = PermissionAction.READ)) return@get

                call.respondSafely(status = HttpStatusCode.OK, message = equipmentUser)
                Telemetry.info(tag = TAG, message = "Fetched equipment user $uuid")
            }

            post {
                if (!call.validateRegistryHeaders()) return@post
                if (!call.validateTime()) return@post
                val userUuid = call.getUserUuid() ?: return@post
                val equipmentUser = call.receive<EquipmentUser>() ?: return@post
                if (!call.validatePermission(permissionService = permissionService, permissionType = PermissionType.EQUIPMENT, action = PermissionAction.LINK_USER)) return@post

                val stored = call.getStored(outcome = equipmentUserUseCases.getEquipmentUser(uuid = equipmentUser.uuid), error = "Error getting equipment user ${equipmentUser.uuid}") { return@post }
                call.getOrRespond(outcome = equipmentUserUseCases.upsertEquipmentUser(equipmentUser = equipmentUser), error = "Error upserting equipment user") ?: return@post

                call.respondSafely(status = HttpStatusCode.OK, message = equipmentUser)
                Telemetry.info(tag = TAG, message = "Upserted equipment user ${equipmentUser.uuid} for user $userUuid")

                call.saveNotification(
                    notificationsUseCases = notificationsUseCases,
                    entityType = EntityType.EQUIPMENT_USER,
                    entityUuid = equipmentUser.uuid
                )

                call.toRegistry(
                    entityType = EntityType.EQUIPMENT_USER,
                    entityUuid = equipmentUser.uuid,
                    payload = encode(value = equipmentUser),
                    change = Registry.Change.of(
                        stored = stored != null,
                        storedDeleted = stored?.deletedAt != null,
                        deleted = equipmentUser.deletedAt != null
                    )
                )?.let { registryUseCases.upsertRegistry(registry = it) }
            }
        }
    }
}

private const val TAG = "EquipmentUserRoute"