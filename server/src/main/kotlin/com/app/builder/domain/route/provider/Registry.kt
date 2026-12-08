package com.app.builder.domain.route.provider

import kotlin.time.Instant
import io.ktor.http.HttpStatusCode
import io.ktor.server.auth.authenticate
import io.ktor.server.routing.Route
import io.ktor.server.routing.get
import io.ktor.server.routing.route
import com.app.builder.core.config.ServerConfigs
import com.app.builder.core.locale.UNIX_EPOCH
import com.app.builder.core.locale.toInstant
import com.app.builder.core.security.toUuid
import com.app.builder.core.telemetry.Telemetry
import com.app.builder.data.http.Query
import com.app.builder.data.http.URL
import com.app.builder.domain.Permission
import com.app.builder.domain.PermissionType
import com.app.builder.domain.permission.PermissionService
import com.app.builder.domain.route.getAccess
import com.app.builder.domain.route.getOrRespond
import com.app.builder.domain.route.getQueryMap
import com.app.builder.domain.route.getUserUuid
import com.app.builder.domain.route.respondSafely
import com.app.builder.domain.route.validateActiveOrDraining
import com.app.builder.domain.route.validateTime
import com.app.builder.domain.usecase.registry.RegistryUseCases

/**
 * Configures the registry routing endpoints for the server.
 * This function sets up the HTTP routes for managing registries.
 * It delegates the core registry business logic to the provided [RegistryUseCases].
 *
 * @param permissionService The permission service.
 * @param registryUseCases The registry use cases used to record request telemetry.
 */
fun Route.registryRoutes(
    permissionService: PermissionService,
    registryUseCases: RegistryUseCases
) {
    authenticate {
        route(path = URL.Registries.path) {
            get {
                if (!call.validateTime()) return@get
                val userUuid = call.getUserUuid() ?: return@get
                val access = call.getAccess(permissionService = permissionService) ?: return@get
                if (!call.validateActiveOrDraining(permissionService = permissionService)) return@get

                val queryMap = call.getQueryMap()
                val lastSyncUtc = queryMap[Query.LastSyncUtc.parameter]?.toInstant() ?: Instant.UNIX_EPOCH
                val cursorUtc = queryMap[Query.CursorUtc.parameter]?.toInstant()
                val cursorUuid = queryMap[Query.CursorUuid.parameter]?.toUuid()
                val pageSize = queryMap[Query.PageSize.parameter]?.toIntOrNull() ?: ServerConfigs.value.pageSize

                val registries = call.getOrRespond(
                    outcome = registryUseCases.getRegistries(
                        userUuid = access.ownerFilter(userUuid = userUuid, permissionType = PermissionType.REGISTRY),
                        lastSyncUtc = lastSyncUtc,
                        cursorUtc = cursorUtc,
                        cursorUuid = cursorUuid,
                        pageSize = pageSize
                    ),
                    error = "Error getting registries"
                ) ?: return@get
                call.respondSafely(status = HttpStatusCode.OK, message = registries)
                Telemetry.info(tag = TAG, message = "Fetched ${registries.size} registries for user $userUuid")
            }
        }
    }
}

private const val TAG = "RegistryRoute"