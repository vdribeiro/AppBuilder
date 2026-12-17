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
import com.app.builder.domain.Permission
import com.app.builder.domain.PermissionType
import com.app.builder.domain.RegisteredCode
import com.app.builder.domain.permission.PermissionService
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
 * Every active account reads the registered codes. Writing one takes the [Permission.WRITE] permission on [PermissionType.NFC], or on [PermissionType.ACCOUNT] for a registered code that logs in to an account.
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
                // A registered code that logs in to an account, before or after the change, is written by a user who can write accounts
                val login = registeredCode.login || dbRegisteredCode?.login == true
                val permissionType = if (login) PermissionType.ACCOUNT else PermissionType.NFC
                if (!call.validatePermission(permissionService = permissionService, permissionType = permissionType, permission = Permission.WRITE)) return@post

                if (!registeredCode.valid) {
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
                    payload = encode(value = registeredCode)
                )?.let { registryUseCases.upsertRegistry(registry = it) }
            }
        }
    }
}

private const val TAG = "RegisteredCodeRoute"
