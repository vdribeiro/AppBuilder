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
import com.app.builder.domain.permission.PermissionAction
import com.app.builder.domain.permission.PermissionService
import com.app.builder.domain.permission.PermissionType
import com.app.builder.domain.registeredcode.RegisteredCode
import com.app.builder.domain.registry.Registry
import com.app.builder.domain.route.getOrRespond
import com.app.builder.domain.route.getParameters
import com.app.builder.domain.route.getQueryMap
import com.app.builder.domain.route.receive
import com.app.builder.domain.route.respondSafely
import com.app.builder.domain.route.saveNotification
import com.app.builder.domain.route.toRegistry
import com.app.builder.domain.route.validateActiveOrDraining
import com.app.builder.domain.route.validateLastSync
import com.app.builder.domain.route.validatePermission
import com.app.builder.domain.route.validateRegistryHeaders
import com.app.builder.domain.route.validateTime
import com.app.builder.domain.usecase.Outcome
import com.app.builder.domain.usecase.notification.NotificationsUseCases
import com.app.builder.domain.usecase.registeredcode.RegisteredCodeUseCases
import com.app.builder.domain.usecase.registry.RegistryUseCases

/**
 * Configures the registered code routing endpoints for the server.
 * This function sets up the HTTP routes for listing, fetching and writing registered codes.
 * Every active account can read the registered codes. Writing one needs the permission of its type of code ([PermissionAction.USE] on [PermissionType.NFC] for an NFC code), and also [PermissionAction.EDIT] on [PermissionType.ACCOUNT] when the code logs in to an account.
 * It delegates the core registered code business logic to the provided [RegisteredCodeUseCases].
 *
 * @param permissionService The permission service.
 * @param registeredCodeUseCases The use cases handling registered code persistence.
 * @param registryUseCases The registry use cases used to record request telemetry.
 * @param notificationsUseCases The use cases saving a notification about every written entity.
 */
fun Route.registeredCodeRoutes(
    permissionService: PermissionService,
    registeredCodeUseCases: RegisteredCodeUseCases,
    registryUseCases: RegistryUseCases,
    notificationsUseCases: NotificationsUseCases
) {
    authenticate {
        route(path = URL.RegisteredCodes.path) {
            get {
                if (!call.validateTime()) return@get
                if (!call.validateActiveOrDraining(permissionService = permissionService)) return@get

                val queryMap = call.getQueryMap()
                val lastSyncUtc = queryMap[Query.LastSyncUtc.parameter]?.toInstant() ?: Instant.UNIX_EPOCH
                if (!call.validateLastSync(lastSyncUtc = lastSyncUtc)) return@get
                val cursorUtc = queryMap[Query.CursorUtc.parameter]?.toInstant()
                val cursorUuid = queryMap[Query.CursorUuid.parameter]?.toUuid()
                val pageSize = queryMap[Query.PageSize.parameter]?.toIntOrNull() ?: ServerConfigs.value.pageSize

                val registeredCodes = call.getOrRespond(
                    outcome = registeredCodeUseCases.getRegisteredCodes(
                        lastSyncUtc = lastSyncUtc,
                        cursorUtc = cursorUtc,
                        cursorUuid = cursorUuid,
                        pageSize = pageSize
                    ),
                    error = "Error getting registered codes"
                ) ?: return@get
                call.respondSafely(status = HttpStatusCode.OK, message = registeredCodes)
                Telemetry.info(tag = TAG, message = "Fetched ${registeredCodes.size} registered codes")
            }

            get(path = "/{uuid}") {
                if (!call.validateTime()) return@get
                if (!call.validateActiveOrDraining(permissionService = permissionService)) return@get

                val uuid = call.getParameters()["uuid"]?.toUuid() ?: run {
                    call.respondSafely(status = HttpStatusCode.BadRequest, message = "Invalid registered code uuid")
                    return@get
                }

                val registeredCode = call.getOrRespond(
                    outcome = registeredCodeUseCases.getRegisteredCode(uuid = uuid),
                    notFound = "Registered code not found",
                    error = "Error getting registered code"
                ) ?: return@get

                call.respondSafely(status = HttpStatusCode.OK, message = registeredCode)
                Telemetry.info(tag = TAG, message = "Fetched registered code $uuid")
            }

            post {
                if (!call.validateRegistryHeaders()) return@post
                if (!call.validateTime()) return@post
                val registeredCode = call.receive<RegisteredCode>() ?: return@post

                val dbRegisteredCode = when (val outcome = registeredCodeUseCases.getRegisteredCode(uuid = registeredCode.uuid)) {
                    is Outcome.Success -> outcome.data
                    Outcome.NotFound -> null
                    is Outcome.Failure -> {
                        call.getOrRespond(outcome = outcome, error = "Error getting registered code ${registeredCode.uuid}")
                        return@post
                    }
                }
                // The user can write the registered code as it is stored and as it is received
                val permissions = registeredCode.writePermissions + dbRegisteredCode?.writePermissions.orEmpty()
                for ([permissionType, action] in permissions) {
                    if (!call.validatePermission(permissionService = permissionService, permissionType = permissionType, action = action)) return@post
                }

                val identifierValid = registeredCode.identifier.isNotBlank() && registeredCode.identifier.length <= MAX_IDENTIFIER_LENGTH
                val placeValid = when (val latitude = registeredCode.latitude) {
                    null -> registeredCode.longitude == null
                    else -> latitude.isLatitude() && registeredCode.longitude?.isLongitude() == true
                }
                if (!identifierValid || !placeValid) {
                    call.respondSafely(status = HttpStatusCode.BadRequest, message = "Invalid registered code parameters")
                    return@post
                }

                val replaced = call.getOrRespond(outcome = registeredCodeUseCases.upsertRegisteredCode(registeredCode = registeredCode), error = "Error upserting registered code") ?: return@post

                call.respondSafely(status = HttpStatusCode.OK, message = registeredCode)
                Telemetry.info(tag = TAG, message = "Upserted registered code ${registeredCode.uuid}, replacing ${replaced.size}")

                (replaced + registeredCode.uuid).forEach { uuid ->
                    call.saveNotification(
                        notificationsUseCases = notificationsUseCases,
                        entityType = EntityType.REGISTERED_CODE,
                        entityUuid = uuid
                    )
                }

                call.toRegistry(
                    entityType = EntityType.REGISTERED_CODE,
                    entityUuid = registeredCode.uuid,
                    payload = encode(value = registeredCode),
                    change = Registry.Change.of(
                        stored = dbRegisteredCode != null,
                        storedDeleted = dbRegisteredCode?.deletedAt != null,
                        deleted = registeredCode.deletedAt != null
                    )
                )?.let { registryUseCases.upsertRegistry(registry = it) }
            }
        }
    }
}

/** The permissions an account needs to write this registered code: the one of its type of code ([PermissionAction.USE] on [PermissionType.NFC] for an NFC code), and also [PermissionAction.EDIT] on [PermissionType.ACCOUNT] when the code logs in to an account. */
private val RegisteredCode.writePermissions: Set<Pair<PermissionType, PermissionAction>>
    get() = setOfNotNull(
        when (type) {
            RegisteredCode.Type.NFC -> PermissionType.NFC to PermissionAction.USE
        },
        (PermissionType.ACCOUNT to PermissionAction.EDIT).takeIf { login }
    )

/** The most characters the identifier of a registered code can have. */
private const val MAX_IDENTIFIER_LENGTH = 128

private const val TAG = "RegisteredCodeRoute"
