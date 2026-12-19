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
import com.app.builder.domain.permission.PermissionScope
import com.app.builder.domain.permission.PermissionService
import com.app.builder.domain.permission.PermissionType
import com.app.builder.domain.permission.writeAction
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
import com.app.builder.domain.route.validateLastSync
import com.app.builder.domain.route.validatePermission
import com.app.builder.domain.route.validateRegistryHeaders
import com.app.builder.domain.route.validateTime
import com.app.builder.domain.timepunch.TimePunch
import com.app.builder.domain.usecase.notification.NotificationsUseCases
import com.app.builder.domain.usecase.registry.RegistryUseCases
import com.app.builder.domain.usecase.timepunch.TimePunchUseCases

/**
 * Configures the time punch routing endpoints for the server.
 * This function sets up the HTTP routes for managing time punches.
 * It delegates the core time punch business logic to the provided [TimePunchUseCases].
 *
 * @param permissionService The permission service.
 * @param timePunchUseCases The collection of use cases handling time punch logic.
 * @param registryUseCases The registry use cases used to record request telemetry.
 * @param notificationsUseCases The use cases saving a notification about every written entity.
 */
fun Route.timePunchRoutes(
    permissionService: PermissionService,
    timePunchUseCases: TimePunchUseCases,
    registryUseCases: RegistryUseCases,
    notificationsUseCases: NotificationsUseCases
) {
    authenticate {
        route(path = URL.TimePunches.path) {
            get {
                if (!call.validateTime()) return@get
                val userUuid = call.getUserUuid() ?: return@get
                val scope = call.getReadScope(permissionService = permissionService, permissionType = PermissionType.TIME_PUNCH) ?: return@get

                val queryMap = call.getQueryMap()
                val lastSyncUtc = queryMap[Query.LastSyncUtc.parameter]?.toInstant() ?: Instant.UNIX_EPOCH
                if (!call.validateLastSync(lastSyncUtc = lastSyncUtc)) return@get
                val cursorUtc = queryMap[Query.CursorUtc.parameter]?.toInstant()
                val cursorUuid = queryMap[Query.CursorUuid.parameter]?.toUuid()
                val pageSize = queryMap[Query.PageSize.parameter]?.toIntOrNull() ?: ServerConfigs.value.pageSize

                val timePunches = call.getOrRespond(
                    outcome = timePunchUseCases.getTimePunches(
                        userUuid = userUuid.takeIf { scope == PermissionScope.MINE },
                        lastSyncUtc = lastSyncUtc,
                        cursorUtc = cursorUtc,
                        cursorUuid = cursorUuid,
                        pageSize = pageSize
                    ),
                    error = "Error getting time punches"
                ) ?: return@get
                call.respondSafely(status = HttpStatusCode.OK, message = timePunches)
                Telemetry.info(tag = TAG, message = "Fetched ${timePunches.size} time punches")
            }

            get(path = "/{uuid}") {
                if (!call.validateTime()) return@get

                val uuid = call.getParameters()["uuid"]?.toUuid() ?: run {
                    call.respondSafely(status = HttpStatusCode.BadRequest, message = "Invalid time punch uuid")
                    return@get
                }

                val timePunch = call.getOrRespond(
                    outcome = timePunchUseCases.getTimePunch(uuid = uuid),
                    notFound = "Time punch not found",
                    error = "Error getting time punch"
                ) ?: return@get

                val mine = timePunch.userUuid == call.getUserUuid()
                if (!call.validatePermission(permissionService = permissionService, permissionType = PermissionType.TIME_PUNCH, action = PermissionAction.READ, mine = mine)) return@get

                call.respondSafely(status = HttpStatusCode.OK, message = timePunch)
                Telemetry.info(tag = TAG, message = "Fetched time punch $uuid")
            }

            post {
                if (!call.validateRegistryHeaders()) return@post
                if (!call.validateTime()) return@post
                val userUuid = call.getUserUuid() ?: return@post
                val timePunch = call.receive<TimePunch>() ?: return@post

                val stored = call.getStored(outcome = timePunchUseCases.getTimePunch(uuid = timePunch.uuid), error = "Error getting time punch ${timePunch.uuid}") { return@post }
                val action = writeAction(
                    permissionType = PermissionType.TIME_PUNCH,
                    stored = stored != null,
                    unchanged = stored?.matches(other = timePunch) == true,
                    storedDeleted = stored?.deletedAt != null,
                    deleted = timePunch.deletedAt != null
                )
                // A time punch is the user's own when it holds that user, both as stored and as received
                val mine = timePunch.userUuid == userUuid && (stored == null || stored.userUuid == userUuid)
                if (!call.validatePermission(permissionService = permissionService, permissionType = PermissionType.TIME_PUNCH, action = action, mine = mine)) return@post

                call.getOrRespond(outcome = timePunchUseCases.upsertTimePunch(timePunch = timePunch), error = "Error upserting time punch") ?: return@post

                call.respondSafely(status = HttpStatusCode.OK, message = timePunch)
                Telemetry.info(tag = TAG, message = "Upserted time punch ${timePunch.uuid} for user $userUuid")

                call.saveNotification(
                    notificationsUseCases = notificationsUseCases,
                    entityType = EntityType.TIME_PUNCH,
                    entityUuid = timePunch.uuid,
                    ownerUuid = timePunch.userUuid
                )

                call.toRegistry(
                    entityType = EntityType.TIME_PUNCH,
                    entityUuid = timePunch.uuid,
                    payload = encode(value = timePunch),
                    change = Registry.Change.of(
                        stored = stored != null,
                        storedDeleted = stored?.deletedAt != null,
                        deleted = timePunch.deletedAt != null
                    )
                )?.let { registryUseCases.upsertRegistry(registry = it) }
            }
        }
    }
}

/**
 * Checks if this time punch holds the same values as [other], comparing its timestamps to the millisecond.
 *
 * @receiver The time punch to compare.
 * @param other The time punch to compare with.
 * @return `true` if both hold the same values, `false` otherwise.
 */
private fun TimePunch.matches(other: TimePunch): Boolean =
    uuid == other.uuid &&
            userUuid == other.userUuid &&
            source == other.source &&
            warning == other.warning &&
            time.toEpochMilliseconds() == other.time.toEpochMilliseconds() &&
            modifiedAt.toEpochMilliseconds() == other.modifiedAt.toEpochMilliseconds() &&
            deletedAt?.toEpochMilliseconds() == other.deletedAt?.toEpochMilliseconds()

private const val TAG = "TimePunchRoute"
