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
import com.app.builder.domain.devicelocation.DeviceLocation
import com.app.builder.domain.permission.Permission
import com.app.builder.domain.permission.PermissionService
import com.app.builder.domain.permission.PermissionType
import com.app.builder.domain.route.getAccess
import com.app.builder.domain.route.getOrRespond
import com.app.builder.domain.route.getParameters
import com.app.builder.domain.route.getQueryMap
import com.app.builder.domain.route.getUserUuid
import com.app.builder.domain.route.receive
import com.app.builder.domain.route.respondSafely
import com.app.builder.domain.route.saveNotification
import com.app.builder.domain.route.toRegistry
import com.app.builder.domain.route.validateActiveOrDraining
import com.app.builder.domain.route.validateLastSync
import com.app.builder.domain.route.validateOwnerOrPermission
import com.app.builder.domain.route.validatePermission
import com.app.builder.domain.route.validateRegistryHeaders
import com.app.builder.domain.route.validateTime
import com.app.builder.domain.usecase.Outcome
import com.app.builder.domain.usecase.devicelocation.DeviceLocationUseCases
import com.app.builder.domain.usecase.notification.NotificationsUseCases
import com.app.builder.domain.usecase.registry.RegistryUseCases

/**
 * Configures the device location routing endpoints for the server.
 * This function sets up the HTTP routes for listing, fetching and reporting device location fixes.
 * It delegates the core device location business logic to the provided [DeviceLocationUseCases].
 *
 * @param permissionService The permission service.
 * @param deviceLocationUseCases The use cases handling device location persistence.
 * @param registryUseCases The registry use cases used to record request telemetry.
 * @param notificationsUseCases The use cases saving a notification about every written entity.
 */
fun Route.deviceLocationRoutes(
    permissionService: PermissionService,
    deviceLocationUseCases: DeviceLocationUseCases,
    registryUseCases: RegistryUseCases,
    notificationsUseCases: NotificationsUseCases
) {
    authenticate {
        route(path = URL.DeviceLocations.path) {
            get {
                if (!call.validateTime()) return@get
                val userUuid = call.getUserUuid() ?: return@get
                val access = call.getAccess(permissionService = permissionService) ?: return@get
                if (!call.validateActiveOrDraining(permissionService = permissionService)) return@get

                val queryMap = call.getQueryMap()
                val lastSyncUtc = queryMap[Query.LastSyncUtc.parameter]?.toInstant() ?: Instant.UNIX_EPOCH
                if (!call.validateLastSync(lastSyncUtc = lastSyncUtc)) return@get
                val cursorUtc = queryMap[Query.CursorUtc.parameter]?.toInstant()
                val cursorUuid = queryMap[Query.CursorUuid.parameter]?.toUuid()
                val pageSize = queryMap[Query.PageSize.parameter]?.toIntOrNull() ?: ServerConfigs.value.pageSize

                val deviceLocations = call.getOrRespond(
                    outcome = deviceLocationUseCases.getDeviceLocations(
                        userUuid = access.ownerFilter(userUuid = userUuid, permissionType = PermissionType.DEVICE_LOCATION),
                        lastSyncUtc = lastSyncUtc,
                        cursorUtc = cursorUtc,
                        cursorUuid = cursorUuid,
                        pageSize = pageSize
                    ),
                    error = "Error getting device locations"
                ) ?: return@get
                call.respondSafely(status = HttpStatusCode.OK, message = deviceLocations)
                Telemetry.info(tag = TAG, message = "Fetched ${deviceLocations.size} device locations")
            }

            get(path = "/{uuid}") {
                if (!call.validateTime()) return@get

                val uuid = call.getParameters()["uuid"]?.toUuid() ?: run {
                    call.respondSafely(status = HttpStatusCode.BadRequest, message = "Invalid device location uuid")
                    return@get
                }

                val deviceLocation = call.getOrRespond(
                    outcome = deviceLocationUseCases.getDeviceLocation(uuid = uuid),
                    notFound = "Device location not found",
                    error = "Error getting device location"
                ) ?: return@get

                // A user with read permission can get any device location, while any other user can only get its own
                if (!call.validateOwnerOrPermission(permissionService = permissionService, ownerUuid = deviceLocation.userUuid, permissionType = PermissionType.DEVICE_LOCATION, permission = Permission.READ)) return@get

                call.respondSafely(status = HttpStatusCode.OK, message = deviceLocation)
                Telemetry.info(tag = TAG, message = "Fetched device location $uuid")
            }

            post {
                if (!call.validateRegistryHeaders()) return@post
                if (!call.validateTime()) return@post
                val userUuid = call.getUserUuid() ?: return@post
                val deviceLocation = call.receive<DeviceLocation>() ?: return@post

                val dbDeviceLocation = when (val outcome = deviceLocationUseCases.getDeviceLocation(uuid = deviceLocation.uuid)) {
                    is Outcome.Success -> outcome.data
                    Outcome.NotFound -> null
                    is Outcome.Failure -> {
                        call.getOrRespond(outcome = outcome, error = "Error getting device location ${deviceLocation.uuid}")
                        return@post
                    }
                }
                // A user with write permission can change any device location, while any other user can only create its own, or send it again unchanged
                val created = deviceLocation.userUuid == userUuid && deviceLocation.deletedAt == null && (dbDeviceLocation == null || dbDeviceLocation.matches(other = deviceLocation))
                val authorized = when {
                    created -> call.validateActiveOrDraining(permissionService = permissionService)
                    else -> call.validatePermission(permissionService = permissionService, permissionType = PermissionType.DEVICE_LOCATION, permission = Permission.WRITE)
                }
                if (!authorized) return@post

                if (!deviceLocation.latitude.isLatitude() || !deviceLocation.longitude.isLongitude()) {
                    call.respondSafely(status = HttpStatusCode.BadRequest, message = "Invalid device location parameters")
                    return@post
                }

                call.getOrRespond(outcome = deviceLocationUseCases.upsertDeviceLocation(deviceLocation = deviceLocation), error = "Error upserting device location") ?: return@post

                call.respondSafely(status = HttpStatusCode.OK, message = deviceLocation)
                Telemetry.info(tag = TAG, message = "Upserted device location ${deviceLocation.uuid} for user $userUuid")

                call.saveNotification(
                    notificationsUseCases = notificationsUseCases,
                    entityType = EntityType.DEVICE_LOCATION,
                    entityUuid = deviceLocation.uuid,
                    ownerUuid = deviceLocation.userUuid
                )

                call.toRegistry(
                    entityType = EntityType.DEVICE_LOCATION,
                    entityUuid = deviceLocation.uuid,
                    payload = encode(value = deviceLocation)
                )?.let { registryUseCases.upsertRegistry(registry = it) }
            }
        }
    }
}

/**
 * Checks if this device location holds the same values as [other], comparing its timestamps to the millisecond.
 *
 * @receiver The device location to compare.
 * @param other The device location to compare with.
 * @return `true` if both hold the same values, `false` otherwise.
 */
private fun DeviceLocation.matches(other: DeviceLocation): Boolean =
    uuid == other.uuid &&
            userUuid == other.userUuid &&
            modifiedAt.toEpochMilliseconds() == other.modifiedAt.toEpochMilliseconds() &&
            deletedAt?.toEpochMilliseconds() == other.deletedAt?.toEpochMilliseconds() &&
            provider == other.provider &&
            fixTime.toEpochMilliseconds() == other.fixTime.toEpochMilliseconds() &&
            deviceTime.toEpochMilliseconds() == other.deviceTime.toEpochMilliseconds() &&
            latitude == other.latitude &&
            longitude == other.longitude &&
            altitude == other.altitude &&
            accuracy == other.accuracy &&
            bearing == other.bearing &&
            speed == other.speed

private const val TAG = "DeviceLocationRoute"
