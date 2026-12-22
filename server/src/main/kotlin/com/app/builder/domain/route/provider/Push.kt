package com.app.builder.domain.route.provider

import kotlinx.coroutines.channels.consumeEach
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import io.ktor.http.HttpStatusCode
import io.ktor.server.auth.authenticate
import io.ktor.server.routing.Route
import io.ktor.server.routing.post
import io.ktor.server.websocket.webSocket
import io.ktor.websocket.CloseReason
import io.ktor.websocket.Frame
import io.ktor.websocket.close
import io.ktor.websocket.readText
import com.app.builder.core.config.ServerConfigs
import com.app.builder.core.config.ServerFlags
import com.app.builder.core.security.toUuid
import com.app.builder.core.telemetry.Telemetry
import com.app.builder.data.http.Query
import com.app.builder.data.http.URL
import com.app.builder.data.serializer.encode
import com.app.builder.domain.EntityType
import com.app.builder.domain.devicetoken.DeviceToken
import com.app.builder.domain.permission.PermissionAction
import com.app.builder.domain.permission.PermissionService
import com.app.builder.domain.permission.PermissionType
import com.app.builder.domain.push.PushPayload
import com.app.builder.domain.push.PushService
import com.app.builder.domain.route.getOrRespond
import com.app.builder.domain.route.getQueryMap
import com.app.builder.domain.route.getUserUuid
import com.app.builder.domain.route.receive
import com.app.builder.domain.route.respondSafely
import com.app.builder.domain.route.toRegistry
import com.app.builder.domain.route.validateActive
import com.app.builder.domain.route.validatePermission
import com.app.builder.domain.route.validateRegistryHeaders
import com.app.builder.domain.usecase.devicetoken.DeviceTokenUseCases
import com.app.builder.domain.usecase.registry.RegistryUseCases

/**
 * Configures the push routing endpoints for the server.
 * This allows authorized users to send a push payload.
 *
 * @param permissionService The permission service.
 * @param pushService The collection of use cases handling push logic.
 * @param registryUseCases The registry use cases used to record request telemetry.
 */
fun Route.pushRoutes(
    permissionService: PermissionService,
    pushService: PushService,
    registryUseCases: RegistryUseCases
) {
    authenticate {
        post(path = URL.Push.path) {
            if (!call.validateRegistryHeaders()) return@post
            if (!call.validatePermission(permissionService = permissionService, permissionType = PermissionType.PUSH, action = PermissionAction.SEND)) return@post
            val pushPayload = call.receive<PushPayload>() ?: return@post
            pushService.sendNotification(pushPayload = pushPayload)
            call.respondSafely(status = HttpStatusCode.OK, message = "Push sent")
            Telemetry.info(tag = TAG, message = "Push sent")

            call.toRegistry(
                entityType = EntityType.NOTIFICATION,
                entityUuid = pushPayload.uuid,
                payload = encode(value = pushPayload)
            )?.let { registryUseCases.upsertRegistry(registry = it) }
        }
    }
}

/**
 * Configures the push socket routing endpoints for the server.
 * This allows devices to request a ticket and set up the WebSocket route for user push payloads.
 *
 * @param permissionService The permission service.
 * @param pushService The collection of use cases handling push logic.
 */
fun Route.pushSocketRoutes(
    permissionService: PermissionService,
    pushService: PushService
) {
    authenticate {
        post(path = URL.Tickets.path) {
            val userUuid = call.getUserUuid() ?: return@post
            if (!call.validateActive(permissionService = permissionService)) return@post
            val ticket = pushService.generateTicket(userUuid = userUuid) ?: run {
                call.respondSafely(status = HttpStatusCode.InternalServerError, message = "Unable to generate ticket")
                return@post
            }

            call.respondSafely(status = HttpStatusCode.OK, message = ticket)
            Telemetry.info(tag = TAG, message = "Generated ticket for user $userUuid")
        }
    }

    webSocket(path = URL.Push.path) {
        val queryMap = call.getQueryMap()
        val ticketUuid = queryMap[Query.TicketUuid.parameter]?.toUuid()
        val deviceUuid = queryMap[Query.DeviceUuid.parameter]?.toUuid()
        if (ticketUuid == null || deviceUuid == null) {
            Telemetry.error(tag = TAG, message = "WebSocket connection rejected: Missing parameters")
            close(reason = CloseReason(code = CloseReason.Codes.VIOLATED_POLICY, message = "Missing parameters"))
            return@webSocket
        }

        val userUuid = pushService.addConnection(ticketUuid = ticketUuid, deviceUuid = deviceUuid, session = this) ?: run {
            Telemetry.error(tag = TAG, message = "Invalid or expired WS ticket used from device $deviceUuid")
            close(reason = CloseReason(code = CloseReason.Codes.VIOLATED_POLICY, message = "Invalid ticket"))
            return@webSocket
        }

        Telemetry.info(tag = TAG, message = "User $userUuid connected device $deviceUuid to push stream")

        val flagJob = launch {
            ServerFlags.flow.first { !it.pushSocket }
            close(reason = CloseReason(code = CloseReason.Codes.GOING_AWAY, message = "Push socket disabled"))
        }
        val configJob = launch {
            ServerConfigs.flow
                .map { it.pushPingInterval to it.pushTimeout }
                .distinctUntilChanged()
                .collect { [pingInterval, timeout] ->
                    pingIntervalMillis = pingInterval
                    timeoutMillis = timeout
                }
        }
        try {
            incoming.consumeEach {
                val uuid = (it as? Frame.Text)?.readText()?.toUuid() ?: return@consumeEach
                pushService.acknowledgePush(pushUuid = uuid)
            }
        } catch (exception: Exception) {
            Telemetry.error(tag = TAG, message = "WebSocket error for user $userUuid in device $deviceUuid: ${exception.localizedMessage}")
        } finally {
            flagJob.cancel()
            configJob.cancel()
            pushService.removeConnection(userUuid = userUuid, deviceUuid = deviceUuid, session = this)
            Telemetry.info(tag = TAG, message = "Device $deviceUuid for user $userUuid disconnected")
        }
    }
}

/**
 * Configures the push Firebase routing endpoints for the server.
 * This allows devices to register their Firebase installation ID.
 *
 * @param permissionService The permission service.
 * @param deviceTokenUseCases The collection of use cases handling device token persistence.
 */
fun Route.pushFirebaseRoutes(
    permissionService: PermissionService,
    deviceTokenUseCases: DeviceTokenUseCases
) {
    authenticate {
        post(path = URL.DeviceTokens.path) {
            val userUuid = call.getUserUuid() ?: return@post
            if (!call.validateActive(permissionService = permissionService)) return@post
            val registration = call.receive<DeviceToken>() ?: return@post
            if (registration.token.isBlank() || registration.deviceUuid == null) {
                call.respondSafely(status = HttpStatusCode.BadRequest, message = "Invalid device token parameters")
                return@post
            }

            call.getOrRespond(
                outcome = deviceTokenUseCases.registerToken(userUuid = userUuid, registration = registration),
                error = "Unable to register device token"
            ) ?: return@post

            call.respondSafely(status = HttpStatusCode.OK, message = "Device token registered")
            Telemetry.info(tag = TAG, message = "Registered device token for user $userUuid")
        }
    }
}

private const val TAG = "PushRoute"