package com.app.builder.domain.route.provider

import io.ktor.http.HttpStatusCode
import io.ktor.server.auth.authenticate
import io.ktor.server.routing.Route
import io.ktor.server.routing.get
import io.ktor.server.routing.post
import io.ktor.server.routing.route
import com.app.builder.core.telemetry.Telemetry
import com.app.builder.data.http.URL
import com.app.builder.domain.EntityType
import com.app.builder.domain.notification.NotificationPreference
import com.app.builder.domain.permission.PermissionService
import com.app.builder.domain.route.getOrRespond
import com.app.builder.domain.route.getUserUuid
import com.app.builder.domain.route.receive
import com.app.builder.domain.route.respondSafely
import com.app.builder.domain.route.saveNotification
import com.app.builder.domain.route.validateActive
import com.app.builder.domain.route.validateTime
import com.app.builder.domain.usecase.notification.NotificationsUseCases

/**
 * Configures the notification preference routing endpoints for the server.
 * Each user reads and writes only its own notification preferences, and a write notifies the user's other devices to sync them.
 *
 * @param permissionService The permission service.
 * @param notificationsUseCases The use cases handling notification preference logic and saving the notification about each write.
 */
fun Route.notificationPreferenceRoutes(
    permissionService: PermissionService,
    notificationsUseCases: NotificationsUseCases
) {
    authenticate {
        route(path = URL.NotificationPreferences.path) {
            get {
                if (!call.validateTime()) return@get
                val userUuid = call.getUserUuid() ?: return@get
                if (!call.validateActive(permissionService = permissionService)) return@get

                val preferences = call.getOrRespond(
                    outcome = notificationsUseCases.getPreferences(userUuid = userUuid),
                    error = "Error getting notification preferences"
                ) ?: return@get

                call.respondSafely(status = HttpStatusCode.OK, message = preferences)
                Telemetry.info(tag = TAG, message = "Fetched the notification preferences of user $userUuid")
            }

            post {
                if (!call.validateTime()) return@post
                val userUuid = call.getUserUuid() ?: return@post
                if (!call.validateActive(permissionService = permissionService)) return@post
                val preference = call.receive<NotificationPreference>() ?: return@post

                val stored = call.getOrRespond(
                    outcome = notificationsUseCases.setPreference(userUuid = userUuid, preference = preference),
                    error = "Error saving notification preference"
                ) ?: return@post

                call.respondSafely(status = HttpStatusCode.OK, message = stored)
                Telemetry.info(tag = TAG, message = "Saved the notification preference of user $userUuid for ${preference.entityType}")

                call.saveNotification(
                    notificationsUseCases = notificationsUseCases,
                    entityType = EntityType.NOTIFICATION,
                    entityUuid = userUuid,
                    ownerUuid = userUuid
                )
            }
        }
    }
}

private const val TAG = "NotificationPreferenceRoute"
