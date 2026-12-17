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
import com.app.builder.domain.route.toRegistry
import com.app.builder.domain.route.validateActiveOrDraining
import com.app.builder.domain.route.validateLastSync
import com.app.builder.domain.route.validateOwnerOrPermission
import com.app.builder.domain.route.validateRegistryHeaders
import com.app.builder.domain.route.validateTime
import com.app.builder.domain.usecase.Outcome
import com.app.builder.domain.usecase.account.AccountUseCases
import com.app.builder.domain.usecase.registry.RegistryUseCases
import com.app.builder.domain.usecase.user.UserUseCases
import com.app.builder.domain.user.User

/**
 * Configures the user routes.
 *
 * @param permissionService The permission service.
 * @param userUseCases The collection of use cases handling user logic.
 * @param accountUseCases The account use cases used to keep users with an active account from being deleted.
 * @param registryUseCases The registry use cases used to record request telemetry.
 */
fun Route.userRoutes(
    permissionService: PermissionService,
    userUseCases: UserUseCases,
    accountUseCases: AccountUseCases,
    registryUseCases: RegistryUseCases
) {
    authenticate {
        route(path = URL.Users.path) {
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

                val users = call.getOrRespond(
                    outcome = userUseCases.getUsers(
                        uuid = access.ownerFilter(userUuid = userUuid, permissionType = PermissionType.USER),
                        lastSyncUtc = lastSyncUtc,
                        cursorUtc = cursorUtc,
                        cursorUuid = cursorUuid,
                        pageSize = pageSize
                    ),
                    error = "Error getting users"
                ) ?: return@get
                call.respondSafely(status = HttpStatusCode.OK, message = users)
                Telemetry.info(tag = TAG, message = "Fetched ${users.size} users")
            }

            get(path = "/{uuid}") {
                if (!call.validateTime()) return@get

                val uuid = call.getParameters()["uuid"]?.toUuid() ?: run {
                    call.respondSafely(status = HttpStatusCode.BadRequest, message = "Invalid user uuid")
                    return@get
                }

                // A user with read permission can get any user, while any other user can only get itself
                if (!call.validateOwnerOrPermission(permissionService = permissionService, ownerUuid = uuid, permissionType = PermissionType.USER, permission = Permission.READ)) return@get

                val user = call.getOrRespond(
                    outcome = userUseCases.getUser(uuid = uuid),
                    notFound = "User not found",
                    error = "Error getting user"
                ) ?: return@get
                call.respondSafely(status = HttpStatusCode.OK, message = user)
                Telemetry.info(tag = TAG, message = "Fetched user $uuid")
            }

            post {
                if (!call.validateRegistryHeaders()) return@post
                if (!call.validateTime()) return@post
                val user = call.receive<User>() ?: return@post

                // A user with write permission can change any user, while any other user can only change itself
                if (!call.validateOwnerOrPermission(permissionService = permissionService, ownerUuid = user.uuid, permissionType = PermissionType.USER, permission = Permission.WRITE)) return@post
                val hasPermission = call.getAccess(permissionService = permissionService)?.permissions?.get(PermissionType.USER) == Permission.WRITE
                val dbUser = when (val outcome = userUseCases.getUser(uuid = user.uuid)) {
                    is Outcome.Success -> outcome.data
                    Outcome.NotFound -> null
                    is Outcome.Failure -> {
                        call.getOrRespond(outcome = outcome, error = "Error getting user ${user.uuid}")
                        return@post
                    }
                }
                // Also, only a user with write permission can change the deleted state.
                val validatedUser = if (hasPermission) user else {
                    dbUser ?: run {
                        call.respondSafely(status = HttpStatusCode.NotFound, message = "User not found")
                        return@post
                    }
                    user.copy(deletedAt = dbUser.deletedAt)
                }
                // A user can only be deleted once its account is disabled
                if (validatedUser.deletedAt != null && dbUser?.deletedAt == null) {
                    val account = when (val outcome = accountUseCases.getAccount(userUuid = validatedUser.uuid)) {
                        is Outcome.Success -> outcome.data
                        Outcome.NotFound -> null
                        is Outcome.Failure -> {
                            call.getOrRespond(outcome = outcome, error = "Error getting the account of user ${validatedUser.uuid}")
                            return@post
                        }
                    }
                    if (account != null && account.deletedAt == null) {
                        call.respondSafely(status = HttpStatusCode.Conflict, message = "Disable the account of user ${validatedUser.uuid} first")
                        return@post
                    }
                }

                call.getOrRespond(outcome = userUseCases.upsertUser(user = validatedUser), error = "Error upserting user") ?: return@post

                call.respondSafely(status = HttpStatusCode.OK, message = validatedUser)
                Telemetry.info(tag = TAG, message = "Upserted user ${validatedUser.uuid}")

                call.toRegistry(
                    entityType = EntityType.USER,
                    entityUuid = validatedUser.uuid,
                    payload = encode(value = validatedUser)
                )?.let { registryUseCases.upsertRegistry(registry = it) }
            }
        }
    }
}

private const val TAG = "UserRoute"