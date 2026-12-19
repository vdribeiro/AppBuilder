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
import com.app.builder.domain.account.Account
import com.app.builder.domain.permission.PermissionAction
import com.app.builder.domain.permission.PermissionScope
import com.app.builder.domain.permission.PermissionService
import com.app.builder.domain.permission.PermissionType
import com.app.builder.domain.permission.UserAccess
import com.app.builder.domain.permission.granted
import com.app.builder.domain.permission.scope
import com.app.builder.domain.registry.Registry
import com.app.builder.domain.route.getAccess
import com.app.builder.domain.route.getOrRespond
import com.app.builder.domain.route.getParameters
import com.app.builder.domain.route.getQueryMap
import com.app.builder.domain.route.getStored
import com.app.builder.domain.route.getUserUuid
import com.app.builder.domain.route.receive
import com.app.builder.domain.route.respondFailure
import com.app.builder.domain.route.respondSafely
import com.app.builder.domain.route.sameAs
import com.app.builder.domain.route.saveNotification
import com.app.builder.domain.route.toRegistry
import com.app.builder.domain.route.validateLastSync
import com.app.builder.domain.route.validatePermission
import com.app.builder.domain.route.validateRegistryHeaders
import com.app.builder.domain.route.validateTime
import com.app.builder.domain.route.validateWrite
import com.app.builder.domain.usecase.account.AccountUseCases
import com.app.builder.domain.usecase.notification.NotificationsUseCases
import com.app.builder.domain.usecase.registry.RegistryUseCases

/**
 * Configures the account routes. Accounts are identified by the UUID of the user they belong to, and are created through the registration route.
 *
 * @param permissionService The permission service, updated whenever an account changes.
 * @param accountUseCases The collection of use cases handling account logic.
 * @param registryUseCases The registry use cases used to record request telemetry.
 * @param notificationsUseCases The use cases saving a notification about every written entity.
 */
fun Route.accountRoutes(
    permissionService: PermissionService,
    accountUseCases: AccountUseCases,
    registryUseCases: RegistryUseCases,
    notificationsUseCases: NotificationsUseCases
) {
    authenticate {
        route(path = URL.Accounts.path) {
            get {
                if (!call.validateTime()) return@get
                val userUuid = call.getUserUuid() ?: return@get
                val access = call.getAccess(permissionService = permissionService) ?: return@get

                val queryMap = call.getQueryMap()
                val lastSyncUtc = queryMap[Query.LastSyncUtc.parameter]?.toInstant() ?: Instant.UNIX_EPOCH
                if (!call.validateLastSync(lastSyncUtc = lastSyncUtc)) return@get
                val cursorUtc = queryMap[Query.CursorUtc.parameter]?.toInstant()
                val cursorUuid = queryMap[Query.CursorUuid.parameter]?.toUuid()
                val pageSize = queryMap[Query.PageSize.parameter]?.toIntOrNull() ?: ServerConfigs.value.pageSize

                val accounts = call.getOrRespond(
                    outcome = accountUseCases.getAccounts(
                        // A deleted account only gets itself, whichever its permissions
                        userUuid = userUuid.takeUnless { access.deletedAt == null && access.permissions.scope(permissionType = PermissionType.ACCOUNT, action = PermissionAction.READ) == PermissionScope.ALL },
                        lastSyncUtc = lastSyncUtc,
                        cursorUtc = cursorUtc,
                        cursorUuid = cursorUuid,
                        pageSize = pageSize
                    ),
                    error = "Error getting accounts"
                ) ?: return@get
                call.respondSafely(status = HttpStatusCode.OK, message = accounts)
                Telemetry.info(tag = TAG, message = "Fetched ${accounts.size} accounts")
            }

            get(path = "/{uuid}") {
                if (!call.validateTime()) return@get
                val userUuid = call.getUserUuid() ?: return@get

                val uuid = call.getParameters()["uuid"]?.toUuid() ?: run {
                    call.respondSafely(status = HttpStatusCode.BadRequest, message = "Invalid user uuid")
                    return@get
                }

                // A user with read permission can get any account, while any other user can only get its own, even once it is deleted
                if (uuid != userUuid && !call.validatePermission(permissionService = permissionService, permissionType = PermissionType.ACCOUNT, action = PermissionAction.READ)) return@get

                val account = call.getOrRespond(
                    outcome = accountUseCases.getAccount(userUuid = uuid),
                    notFound = "Account not found",
                    error = "Error getting account"
                ) ?: return@get
                call.respondSafely(status = HttpStatusCode.OK, message = account)
                Telemetry.info(tag = TAG, message = "Fetched the account of user $uuid")

                if (uuid != userUuid) {
                    call.toRegistry(
                        entityType = EntityType.ACCOUNT,
                        entityUuid = uuid
                    )?.let { registryUseCases.upsertRegistry(registry = it) }
                }
            }

            post {
                if (!call.validateRegistryHeaders()) return@post
                if (!call.validateTime()) return@post
                val userUuid = call.getUserUuid() ?: return@post
                val account = call.receive<Account>() ?: return@post
                val dbAccount = call.getStored(
                    outcome = accountUseCases.getAccount(userUuid = account.userUuid),
                    error = "Error getting the account of user ${account.userUuid}"
                ) { return@post }
                val authorized = call.validateWrite(
                    permissionService = permissionService,
                    permissionType = PermissionType.ACCOUNT,
                    stored = dbAccount != null,
                    unchanged = dbAccount?.sameAs(other = account) == true,
                    storedDeleted = dbAccount?.deletedAt != null,
                    deleted = account.deletedAt != null
                )
                if (!authorized) return@post
                if (account.permissions != account.permissions.granted()) {
                    call.respondFailure(status = HttpStatusCode.BadRequest, message = "Invalid account permissions")
                    return@post
                }

                // A user can change neither the permissions, the disabled state, the login methods nor the minimum tag login tier of its own account
                if (account.userUuid == userUuid) {
                    val stored = call.getOrRespond(
                        outcome = accountUseCases.getAccount(userUuid = userUuid),
                        notFound = "Account not found",
                        error = "Error getting account"
                    ) ?: return@post
                    if (account.permissions != stored.permissions || account.deletedAt != stored.deletedAt || account.loginMethods != stored.loginMethods || account.minTagLoginTier != stored.minTagLoginTier) {
                        call.respondFailure(status = HttpStatusCode.Forbidden, message = "Not authorized to change the permissions, the disabled state, the login methods or the minimum tag login tier of the own account")
                        return@post
                    }
                }

                call.getOrRespond(
                    outcome = accountUseCases.upsertAccount(account = account),
                    invalid = "No active account would keep account write permission",
                    notFound = "Account not found",
                    conflict = "The username is taken",
                    error = "Error upserting account"
                ) ?: return@post
                permissionService.set(userUuid = account.userUuid, access = UserAccess(permissions = account.permissions, deletedAt = account.deletedAt))

                call.respondSafely(status = HttpStatusCode.OK, message = account)
                Telemetry.info(tag = TAG, message = "Upserted the account of user ${account.userUuid}")

                call.saveNotification(
                    notificationsUseCases = notificationsUseCases,
                    entityType = EntityType.ACCOUNT,
                    entityUuid = account.userUuid,
                    ownerUuid = account.userUuid
                )

                call.toRegistry(
                    entityType = EntityType.ACCOUNT,
                    entityUuid = account.userUuid,
                    payload = encode(value = account),
                    change = Registry.Change.of(
                        stored = dbAccount != null,
                        storedDeleted = dbAccount?.deletedAt != null,
                        deleted = account.deletedAt != null
                    )
                )?.let { registryUseCases.upsertRegistry(registry = it) }
            }
        }
    }
}

private const val TAG = "AccountRoute"
