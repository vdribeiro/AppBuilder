package com.app.builder.domain.route.provider

import io.ktor.http.HttpStatusCode
import io.ktor.server.auth.authenticate
import io.ktor.server.routing.Route
import io.ktor.server.routing.get
import io.ktor.server.routing.post
import com.app.builder.core.config.ClientConfigs
import com.app.builder.core.config.ClientFlags
import com.app.builder.core.config.ServerConfigs
import com.app.builder.core.config.ServerFlags
import com.app.builder.core.kotlin.isHttpsUri
import com.app.builder.core.telemetry.Telemetry
import com.app.builder.data.http.Header
import com.app.builder.data.http.URL
import com.app.builder.data.serializer.encode
import com.app.builder.domain.EntityType
import com.app.builder.domain.permission.PermissionAction
import com.app.builder.domain.permission.PermissionService
import com.app.builder.domain.permission.PermissionType
import com.app.builder.domain.push.BroadcastService
import com.app.builder.domain.push.PushPayload
import com.app.builder.domain.route.getOrRespond
import com.app.builder.domain.route.receive
import com.app.builder.domain.route.respondFailure
import com.app.builder.domain.route.respondRevalidated
import com.app.builder.domain.route.respondSafely
import com.app.builder.domain.route.toRegistry
import com.app.builder.domain.route.validatePermission
import com.app.builder.domain.route.validateRegistryHeaders
import com.app.builder.domain.usecase.config.ConfigUseCases
import com.app.builder.domain.usecase.registry.RegistryUseCases

/**
 * Configures the config routes.
 *
 * @param permissionService The permission service.
 * @param configUseCases The collection of use cases handling config logic.
 * @param broadcastService The service broadcasting a [PushPayload.Configs] after each update.
 * @param registryUseCases The registry use cases used to record request telemetry.
 */
fun Route.configRoutes(
    permissionService: PermissionService,
    configUseCases: ConfigUseCases,
    broadcastService: BroadcastService,
    registryUseCases: RegistryUseCases
) {
    get(path = URL.ClientFlags.path) {
        when (call.respondRevalidated(message = ClientFlags.value)) {
            true -> Telemetry.info(tag = TAG, message = "Fetched client flags")
            false -> Telemetry.info(tag = TAG, message = "Client flags not modified")
        }
    }
    get(path = URL.ClientConfigs.path) {
        when (call.respondRevalidated(message = ClientConfigs.value)) {
            true -> Telemetry.info(tag = TAG, message = "Fetched client configs")
            false -> Telemetry.info(tag = TAG, message = "Client configs not modified")
        }
    }

    authenticate {
        post(path = URL.ClientFlags.path) {
            if (!call.validateRegistryHeaders()) return@post
            if (!call.validatePermission(permissionService = permissionService, permissionType = PermissionType.CONFIG, action = PermissionAction.EDIT)) return@post
            val flags = call.receive<ClientFlags>() ?: return@post
            call.getOrRespond(outcome = configUseCases.updateClientFeatureFlags(flags = flags), error = "Unable to update client flags") ?: return@post
            call.respondSafely(status = HttpStatusCode.OK, message = ClientFlags.value)
            Telemetry.info(tag = TAG, message = "Updated client flags")

            if (ServerFlags.value.broadcastStream || ServerFlags.value.broadcastFirebase) broadcastService.broadcast(pushPayload = PushPayload.Configs())

            call.toRegistry(entityType = EntityType.CLIENT_FLAG, payload = encode(value = ClientFlags.value))?.let { registryUseCases.upsertRegistry(registry = it) }
        }

        post(path = URL.ClientConfigs.path) {
            if (!call.validateRegistryHeaders()) return@post
            if (!call.validatePermission(permissionService = permissionService, permissionType = PermissionType.CONFIG, action = PermissionAction.EDIT)) return@post
            val configs = call.receive<ClientConfigs>() ?: return@post
            call.getOrRespond(outcome = configUseCases.updateClientConfigs(configs = configs), error = "Unable to update client configs") ?: return@post
            call.respondSafely(status = HttpStatusCode.OK, message = ClientConfigs.value)
            Telemetry.info(tag = TAG, message = "Updated client configs")

            if (ServerFlags.value.broadcastStream || ServerFlags.value.broadcastFirebase) broadcastService.broadcast(pushPayload = PushPayload.Configs())

            call.toRegistry(entityType = EntityType.CLIENT_CONFIG, payload = encode(value = ClientConfigs.value))?.let { registryUseCases.upsertRegistry(registry = it) }
        }

        get(path = URL.ServerFlags.path) {
            if (!call.validatePermission(permissionService = permissionService, permissionType = PermissionType.CONFIG, action = PermissionAction.READ)) return@get
            call.respondSafely(status = HttpStatusCode.OK, message = ServerFlags.value)
            Telemetry.info(tag = TAG, message = "Fetched server flags")
        }

        get(path = URL.ServerConfigs.path) {
            if (!call.validatePermission(permissionService = permissionService, permissionType = PermissionType.CONFIG, action = PermissionAction.READ)) return@get
            call.respondSafely(status = HttpStatusCode.OK, message = ServerConfigs.value)
            Telemetry.info(tag = TAG, message = "Fetched server configs")
        }

        post(path = URL.ServerFlags.path) {
            if (!call.validateRegistryHeaders()) return@post
            if (!call.validatePermission(permissionService = permissionService, permissionType = PermissionType.CONFIG, action = PermissionAction.EDIT)) return@post
            val flags = call.receive<ServerFlags>() ?: return@post
            call.getOrRespond(outcome = configUseCases.updateServerFeatureFlags(flags = flags), error = "Unable to update server flags") ?: return@post
            call.respondSafely(status = HttpStatusCode.OK, message = ServerFlags.value)
            Telemetry.info(tag = TAG, message = "Updated server flags")

            call.toRegistry(entityType = EntityType.SERVER_FLAG, payload = encode(value = ServerFlags.value))?.let { registryUseCases.upsertRegistry(registry = it) }
        }

        post(path = URL.ServerConfigs.path) {
            if (!call.validateRegistryHeaders()) return@post
            if (!call.validatePermission(permissionService = permissionService, permissionType = PermissionType.CONFIG, action = PermissionAction.EDIT)) return@post
            val configs = call.receive<ServerConfigs>() ?: return@post
            if (!configs.isUpdateValid(appVersionNumber = call.request.headers[Header.AppVersionNumber.header]?.toLongOrNull() ?: 0)) {
                call.respondFailure(status = HttpStatusCode.BadRequest, message = "Invalid minimum app version or update link")
                return@post
            }
            call.getOrRespond(outcome = configUseCases.updateServerConfigs(configs = configs), error = "Unable to update server configs") ?: return@post
            call.respondSafely(status = HttpStatusCode.OK, message = ServerConfigs.value)
            Telemetry.info(tag = TAG, message = "Updated server configs")

            call.toRegistry(entityType = EntityType.SERVER_CONFIG, payload = encode(value = ServerConfigs.value))?.let { registryUseCases.upsertRegistry(registry = it) }
        }
    }
}

/**
 * Whether an app may save these configs: [ServerConfigs.minClientVersion] is not newer than its version and every update link is empty or an `https` web address.
 *
 * @receiver The configs to check.
 * @param appVersionNumber The number of the version of the app saving them.
 * @return `true` if they may be saved.
 */
private fun ServerConfigs.isUpdateValid(appVersionNumber: Long): Boolean =
    minClientVersion <= appVersionNumber && listOf(
        updateLinkAndroid,
        updateLinkIos,
        updateLinkMac,
        updateLinkWindows,
        updateLinkLinux
    ).all { it.isEmpty() || it.isHttpsUri() }

private const val TAG = "ConfigRoute"