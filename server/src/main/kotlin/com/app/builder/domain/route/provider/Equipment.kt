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
import com.app.builder.domain.equipment.Equipment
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
import com.app.builder.domain.route.validateEquipmentPermission
import com.app.builder.domain.route.validateLastSync
import com.app.builder.domain.route.validateRegistryHeaders
import com.app.builder.domain.route.validateTime
import com.app.builder.domain.usecase.equipment.EquipmentUseCases
import com.app.builder.domain.usecase.notification.NotificationsUseCases
import com.app.builder.domain.usecase.registry.RegistryUseCases

/**
 * Configures the equipment routing endpoints for the server.
 * This function sets up the HTTP routes for managing equipments.
 * It delegates the core equipment business logic to the provided [EquipmentUseCases].
 *
 * @param permissionService The permission service.
 * @param equipmentUseCases The collection of use cases handling equipment logic.
 * @param registryUseCases The registry use cases used to record request telemetry.
 * @param notificationsUseCases The use cases saving a notification about every written entity.
 */
fun Route.equipmentRoutes(
    permissionService: PermissionService,
    equipmentUseCases: EquipmentUseCases,
    registryUseCases: RegistryUseCases,
    notificationsUseCases: NotificationsUseCases
) {
    authenticate {
        route(path = URL.Equipments.path) {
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

                val equipments = call.getOrRespond(
                    outcome = equipmentUseCases.getEquipments(userUuid = userUuid.takeIf { scope == PermissionScope.MINE }, lastSyncUtc = lastSyncUtc, cursorUtc = cursorUtc, cursorUuid = cursorUuid, pageSize = pageSize),
                    error = "Error getting equipments"
                ) ?: return@get
                call.respondSafely(status = HttpStatusCode.OK, message = equipments)
                Telemetry.info(tag = TAG, message = "Fetched ${equipments.size} equipments")
            }

            get(path = "/{uuid}") {
                if (!call.validateTime()) return@get

                val uuid = call.getParameters()["uuid"]?.toUuid() ?: run {
                    call.respondSafely(status = HttpStatusCode.BadRequest, message = "Invalid equipment uuid")
                    return@get
                }
                if (!call.validateEquipmentPermission(permissionService = permissionService, equipmentUseCases = equipmentUseCases, equipmentUuid = uuid, action = PermissionAction.READ)) return@get

                val equipment = call.getOrRespond(
                    outcome = equipmentUseCases.getEquipment(uuid = uuid),
                    notFound = "Equipment not found",
                    error = "Error getting equipment"
                ) ?: return@get
                call.respondSafely(status = HttpStatusCode.OK, message = equipment)
                Telemetry.info(tag = TAG, message = "Fetched equipment $uuid")
            }

            post {
                if (!call.validateRegistryHeaders()) return@post
                if (!call.validateTime()) return@post
                val userUuid = call.getUserUuid() ?: return@post
                val access = call.getAccess(permissionService = permissionService) ?: return@post
                val equipment = call.receive<Equipment>() ?: return@post
                val stored = call.getStored(outcome = equipmentUseCases.getEquipment(uuid = equipment.uuid), error = "Error getting equipment ${equipment.uuid}") { return@post }
                val action = writeAction(
                    permissionType = PermissionType.EQUIPMENT,
                    stored = stored != null,
                    unchanged = stored?.sameAs(other = equipment) == true,
                    storedDeleted = stored?.deletedAt != null,
                    deleted = equipment.deletedAt != null
                )
                if (!call.validateEquipmentPermission(permissionService = permissionService, equipmentUseCases = equipmentUseCases, equipmentUuid = equipment.uuid, action = action)) return@post

                call.getOrRespond(
                    outcome = equipmentUseCases.upsertEquipment(
                        equipment = equipment,
                        // A new equipment is linked to the user that creates it when that user only reads its own equipments
                        linkedUserUuid = userUuid.takeIf { stored == null && access.permissions.scope(permissionType = PermissionType.EQUIPMENT, action = PermissionAction.READ) == PermissionScope.MINE }
                    ),
                    error = "Error upserting equipment"
                ) ?: return@post

                call.respondSafely(status = HttpStatusCode.OK, message = equipment)
                Telemetry.info(tag = TAG, message = "Upserted equipment ${equipment.uuid} for user $userUuid")

                call.saveNotification(
                    notificationsUseCases = notificationsUseCases,
                    entityType = EntityType.EQUIPMENT,
                    entityUuid = equipment.uuid
                )

                call.toRegistry(
                    entityType = EntityType.EQUIPMENT,
                    entityUuid = equipment.uuid,
                    payload = encode(value = equipment),
                    change = Registry.Change.of(
                        stored = stored != null,
                        storedDeleted = stored?.deletedAt != null,
                        deleted = equipment.deletedAt != null
                    )
                )?.let { registryUseCases.upsertRegistry(registry = it) }
            }
        }
    }
}

private const val TAG = "EquipmentRoute"