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
import com.app.builder.domain.registry.Registry
import com.app.builder.domain.route.getOrRespond
import com.app.builder.domain.route.getParameters
import com.app.builder.domain.route.getQueryMap
import com.app.builder.domain.route.getReadScope
import com.app.builder.domain.route.getStored
import com.app.builder.domain.route.getUserUuid
import com.app.builder.domain.route.receive
import com.app.builder.domain.route.respondSafely
import com.app.builder.domain.route.sameAs
import com.app.builder.domain.route.saveNotification
import com.app.builder.domain.route.toRegistry
import com.app.builder.domain.route.validateLastSync
import com.app.builder.domain.route.validatePermission
import com.app.builder.domain.route.validateRegistryHeaders
import com.app.builder.domain.route.validateTime
import com.app.builder.domain.route.validateWrite
import com.app.builder.domain.task.Task
import com.app.builder.domain.usecase.notification.NotificationsUseCases
import com.app.builder.domain.usecase.registry.RegistryUseCases
import com.app.builder.domain.usecase.task.TaskUseCases

/**
 * Configures the task routing endpoints for the server.
 * This function sets up the HTTP routes for managing tasks.
 * It delegates the core task business logic to the provided [TaskUseCases].
 *
 * @param permissionService The permission service.
 * @param taskUseCases The collection of use cases handling task logic.
 * @param registryUseCases The registry use cases used to record request telemetry.
 * @param notificationsUseCases The use cases saving a notification about every written entity.
 */
fun Route.taskRoutes(
    permissionService: PermissionService,
    taskUseCases: TaskUseCases,
    registryUseCases: RegistryUseCases,
    notificationsUseCases: NotificationsUseCases
) {
    authenticate {
        route(path = URL.Tasks.path) {
            get {
                if (!call.validateTime()) return@get
                val userUuid = call.getUserUuid() ?: return@get
                val scope = call.getReadScope(permissionService = permissionService, permissionType = PermissionType.TASK) ?: return@get

                val queryMap = call.getQueryMap()
                val lastSyncUtc = queryMap[Query.LastSyncUtc.parameter]?.toInstant() ?: Instant.UNIX_EPOCH
                if (!call.validateLastSync(lastSyncUtc = lastSyncUtc)) return@get
                val cursorUtc = queryMap[Query.CursorUtc.parameter]?.toInstant()
                val cursorUuid = queryMap[Query.CursorUuid.parameter]?.toUuid()
                val pageSize = queryMap[Query.PageSize.parameter]?.toIntOrNull() ?: ServerConfigs.value.pageSize

                val tasks = call.getOrRespond(
                    outcome = taskUseCases.getTasks(
                        userUuid = userUuid.takeIf { scope == PermissionScope.MINE },
                        lastSyncUtc = lastSyncUtc,
                        cursorUtc = cursorUtc,
                        cursorUuid = cursorUuid,
                        pageSize = pageSize
                    ),
                    error = "Error getting tasks"
                ) ?: return@get
                call.respondSafely(status = HttpStatusCode.OK, message = tasks)
                Telemetry.info(tag = TAG, message = "Fetched ${tasks.size} tasks")
            }

            get(path = "/{uuid}") {
                if (!call.validateTime()) return@get

                val uuid = call.getParameters()["uuid"]?.toUuid() ?: run {
                    call.respondSafely(status = HttpStatusCode.BadRequest, message = "Invalid task uuid")
                    return@get
                }

                val task = call.getOrRespond(
                    outcome = taskUseCases.getTask(uuid = uuid),
                    notFound = "Task not found",
                    error = "Error getting task"
                ) ?: return@get

                val mine = task.userUuid == call.getUserUuid()
                if (!call.validatePermission(permissionService = permissionService, permissionType = PermissionType.TASK, action = PermissionAction.READ, mine = mine)) return@get

                call.respondSafely(status = HttpStatusCode.OK, message = task)
                Telemetry.info(tag = TAG, message = "Fetched task $uuid")
            }

            post {
                if (!call.validateRegistryHeaders()) return@post
                if (!call.validateTime()) return@post
                val userUuid = call.getUserUuid() ?: return@post
                val task = call.receive<Task>() ?: return@post
                val stored = call.getStored(outcome = taskUseCases.getTask(uuid = task.uuid), error = "Error getting task ${task.uuid}") { return@post }
                val authorized = call.validateWrite(
                    permissionService = permissionService,
                    permissionType = PermissionType.TASK,
                    stored = stored != null,
                    unchanged = stored?.sameAs(other = task) == true,
                    storedDeleted = stored?.deletedAt != null,
                    deleted = task.deletedAt != null,
                    // A task is the user's own when it is assigned to that user, both as stored and as received
                    mine = task.userUuid == userUuid && (stored == null || stored.userUuid == userUuid)
                )
                if (!authorized) return@post

                call.getOrRespond(outcome = taskUseCases.upsertTask(task = task), error = "Error upserting task") ?: return@post

                call.respondSafely(status = HttpStatusCode.OK, message = task)
                Telemetry.info(tag = TAG, message = "Upserted task ${task.uuid} for user $userUuid")

                call.saveNotification(
                    notificationsUseCases = notificationsUseCases,
                    entityType = EntityType.TASK,
                    entityUuid = task.uuid,
                    ownerUuid = task.userUuid
                )

                call.toRegistry(
                    entityType = EntityType.TASK,
                    entityUuid = task.uuid,
                    payload = encode(value = task),
                    change = Registry.Change.of(
                        stored = stored != null,
                        storedDeleted = stored?.deletedAt != null,
                        deleted = task.deletedAt != null
                    )
                )?.let { registryUseCases.upsertRegistry(registry = it) }
            }
        }
    }
}

private const val TAG = "TaskRoute"