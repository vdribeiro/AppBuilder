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
import com.app.builder.domain.permission.PermissionAction
import com.app.builder.domain.permission.PermissionService
import com.app.builder.domain.permission.PermissionType
import com.app.builder.domain.permission.granted
import com.app.builder.domain.registry.Registry
import com.app.builder.domain.role.Role
import com.app.builder.domain.route.getOrRespond
import com.app.builder.domain.route.getParameters
import com.app.builder.domain.route.getQueryMap
import com.app.builder.domain.route.getStored
import com.app.builder.domain.route.getUserUuid
import com.app.builder.domain.route.receive
import com.app.builder.domain.route.respondSafely
import com.app.builder.domain.route.sameAs
import com.app.builder.domain.route.saveNotification
import com.app.builder.domain.route.toRegistry
import com.app.builder.domain.route.validateLastSync
import com.app.builder.domain.route.validatePermission
import com.app.builder.domain.route.validateRegistryHeaders
import com.app.builder.domain.route.validateTime
import com.app.builder.domain.usecase.notification.NotificationsUseCases
import com.app.builder.domain.usecase.registry.RegistryUseCases
import com.app.builder.domain.usecase.role.RoleUseCases

/**
 * Configures the role routing endpoints for the server.
 * This function sets up the HTTP routes for managing roles. Every account can read them, and saving or deleting one needs [PermissionAction.EDIT] on [PermissionType.ACCOUNT].
 * A role is refused when its permissions are not valid: an action its permission type does not have, or a scope the action cannot be granted in.
 * It delegates the core role business logic to the provided [RoleUseCases].
 *
 * @param permissionService The permission service.
 * @param roleUseCases The collection of use cases handling role logic.
 * @param registryUseCases The registry use cases used to record request telemetry.
 * @param notificationsUseCases The use cases saving a notification about every written entity.
 */
fun Route.roleRoutes(
    permissionService: PermissionService,
    roleUseCases: RoleUseCases,
    registryUseCases: RegistryUseCases,
    notificationsUseCases: NotificationsUseCases
) {
    authenticate {
        route(path = URL.Roles.path) {
            get {
                if (!call.validateTime()) return@get

                val queryMap = call.getQueryMap()
                val lastSyncUtc = queryMap[Query.LastSyncUtc.parameter]?.toInstant() ?: Instant.UNIX_EPOCH
                if (!call.validateLastSync(lastSyncUtc = lastSyncUtc)) return@get
                val cursorUtc = queryMap[Query.CursorUtc.parameter]?.toInstant()
                val cursorUuid = queryMap[Query.CursorUuid.parameter]?.toUuid()
                val pageSize = queryMap[Query.PageSize.parameter]?.toIntOrNull() ?: ServerConfigs.value.pageSize

                val roles = call.getOrRespond(
                    outcome = roleUseCases.getRoles(lastSyncUtc = lastSyncUtc, cursorUtc = cursorUtc, cursorUuid = cursorUuid, pageSize = pageSize),
                    error = "Error getting roles"
                ) ?: return@get
                call.respondSafely(status = HttpStatusCode.OK, message = roles)
                Telemetry.info(tag = TAG, message = "Fetched ${roles.size} roles")
            }

            get(path = "/{uuid}") {
                if (!call.validateTime()) return@get

                val uuid = call.getParameters()["uuid"]?.toUuid() ?: run {
                    call.respondSafely(status = HttpStatusCode.BadRequest, message = "Invalid role uuid")
                    return@get
                }

                val role = call.getOrRespond(
                    outcome = roleUseCases.getRole(uuid = uuid),
                    notFound = "Role not found",
                    error = "Error getting role"
                ) ?: return@get
                call.respondSafely(status = HttpStatusCode.OK, message = role)
                Telemetry.info(tag = TAG, message = "Fetched role $uuid")
            }

            post {
                if (!call.validateRegistryHeaders()) return@post
                if (!call.validateTime()) return@post
                val userUuid = call.getUserUuid() ?: return@post
                val role = call.receive<Role>() ?: return@post
                val stored = call.getStored(outcome = roleUseCases.getRole(uuid = role.uuid), error = "Error getting role ${role.uuid}") { return@post }
                if (stored?.sameAs(other = role) != true && !call.validatePermission(permissionService = permissionService, permissionType = PermissionType.ACCOUNT, action = PermissionAction.EDIT)) return@post
                if (role.permissions != role.permissions.granted()) {
                    call.respondSafely(status = HttpStatusCode.BadRequest, message = "Invalid role permissions")
                    return@post
                }

                call.getOrRespond(outcome = roleUseCases.upsertRole(role = role), error = "Error upserting role") ?: return@post

                call.respondSafely(status = HttpStatusCode.OK, message = role)
                Telemetry.info(tag = TAG, message = "Upserted role ${role.uuid} for user $userUuid")

                call.saveNotification(
                    notificationsUseCases = notificationsUseCases,
                    entityType = EntityType.ROLE,
                    entityUuid = role.uuid
                )

                call.toRegistry(
                    entityType = EntityType.ROLE,
                    entityUuid = role.uuid,
                    payload = encode(value = role),
                    change = Registry.Change.of(
                        stored = stored != null,
                        storedDeleted = stored?.deletedAt != null,
                        deleted = role.deletedAt != null
                    )
                )?.let { registryUseCases.upsertRegistry(registry = it) }
            }
        }
    }
}

private const val TAG = "RoleRoute"