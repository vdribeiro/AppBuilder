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
import com.app.builder.domain.permission.grants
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
import com.app.builder.domain.route.toRegistry
import com.app.builder.domain.route.validateLastSync
import com.app.builder.domain.route.validateOwnerOrPermission
import com.app.builder.domain.route.validatePermission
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
                val scope = call.getReadScope(permissionService = permissionService, permissionType = PermissionType.USER, own = true) ?: return@get

                val queryMap = call.getQueryMap()
                val lastSyncUtc = queryMap[Query.LastSyncUtc.parameter]?.toInstant() ?: Instant.UNIX_EPOCH
                if (!call.validateLastSync(lastSyncUtc = lastSyncUtc)) return@get
                val cursorUtc = queryMap[Query.CursorUtc.parameter]?.toInstant()
                val cursorUuid = queryMap[Query.CursorUuid.parameter]?.toUuid()
                val pageSize = queryMap[Query.PageSize.parameter]?.toIntOrNull() ?: ServerConfigs.value.pageSize

                val users = call.getOrRespond(
                    outcome = userUseCases.getUsers(
                        uuid = userUuid.takeIf { scope == PermissionScope.MINE },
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
                if (!call.validateOwnerOrPermission(permissionService = permissionService, ownerUuid = uuid, permissionType = PermissionType.USER, action = PermissionAction.READ)) return@get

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
                val received = call.receive<User>() ?: return@post

                val userUuid = call.getUserUuid() ?: return@post
                val access = call.getAccess(permissionService = permissionService) ?: return@post
                val dbUser = call.getStored(outcome = userUseCases.getUser(uuid = received.uuid), error = "Error getting user ${received.uuid}") { return@post }
                // An account that edits only its own user can't restore it
                val restorable = received.uuid != userUuid || access.permissions.grants(permissionType = PermissionType.USER, action = PermissionAction.EDIT)
                val user = if (dbUser?.deletedAt != null && !restorable) received.copy(deletedAt = dbUser.deletedAt) else received
                val action = writeAction(
                    permissionType = PermissionType.USER,
                    stored = dbUser != null,
                    unchanged = dbUser?.sameAs(other = user) == true,
                    storedDeleted = dbUser?.deletedAt != null,
                    deleted = user.deletedAt != null
                )
                if (!call.validatePermission(permissionService = permissionService, permissionType = PermissionType.USER, action = action, mine = user.uuid == userUuid)) return@post
                // A user can only be deleted once its account is disabled
                if (user.deletedAt != null && dbUser?.deletedAt == null) {
                    val account = when (val outcome = accountUseCases.getAccount(userUuid = user.uuid)) {
                        is Outcome.Success -> outcome.data
                        Outcome.NotFound -> null
                        is Outcome.Failure -> {
                            call.getOrRespond(outcome = outcome, error = "Error getting the account of user ${user.uuid}")
                            return@post
                        }
                    }
                    if (account != null && account.deletedAt == null) {
                        call.respondSafely(status = HttpStatusCode.Conflict, message = "Disable the account of user ${user.uuid} first")
                        return@post
                    }
                }

                call.getOrRespond(outcome = userUseCases.upsertUser(user = user), error = "Error upserting user") ?: return@post

                call.respondSafely(status = HttpStatusCode.OK, message = user)
                Telemetry.info(tag = TAG, message = "Upserted user ${user.uuid}")

                call.toRegistry(
                    entityType = EntityType.USER,
                    entityUuid = user.uuid,
                    payload = encode(value = user),
                    change = Registry.Change.of(
                        stored = dbUser != null,
                        storedDeleted = dbUser?.deletedAt != null,
                        deleted = user.deletedAt != null
                    )
                )?.let { registryUseCases.upsertRegistry(registry = it) }
            }
        }
    }
}

private const val TAG = "UserRoute"