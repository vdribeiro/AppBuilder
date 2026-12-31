package com.app.builder.domain.route.provider

import kotlin.time.Instant
import kotlin.uuid.Uuid
import io.ktor.http.ContentDisposition
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.ApplicationCall
import io.ktor.server.auth.authenticate
import io.ktor.server.request.receiveChannel
import io.ktor.server.response.header
import io.ktor.server.response.respondBytesWriter
import io.ktor.server.routing.Route
import io.ktor.server.routing.get
import io.ktor.server.routing.post
import io.ktor.server.routing.route
import io.ktor.utils.io.copyAndClose
import com.app.builder.core.config.ServerConfigs
import com.app.builder.core.locale.UNIX_EPOCH
import com.app.builder.core.locale.toInstant
import com.app.builder.core.security.toUuid
import com.app.builder.core.telemetry.Telemetry
import com.app.builder.data.http.Query
import com.app.builder.data.http.URL
import com.app.builder.data.serializer.encode
import com.app.builder.domain.EntityType
import com.app.builder.domain.file.FileMetadata
import com.app.builder.domain.permission.PermissionAction
import com.app.builder.domain.permission.PermissionScope
import com.app.builder.domain.permission.PermissionService
import com.app.builder.domain.permission.PermissionType
import com.app.builder.domain.permission.grants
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
import com.app.builder.domain.route.saveNotification
import com.app.builder.domain.route.toRegistry
import com.app.builder.domain.route.validateLastSync
import com.app.builder.domain.route.validatePermission
import com.app.builder.domain.route.validateRegistryHeaders
import com.app.builder.domain.route.validateTime
import com.app.builder.domain.route.validateWrite
import com.app.builder.domain.usecase.file.FileUseCases
import com.app.builder.domain.usecase.notification.NotificationsUseCases
import com.app.builder.domain.usecase.registry.RegistryUseCases

/**
 * Configures the file routing endpoints for the server.
 * This function sets up the HTTP routes for listing, uploading, downloading, updating and deleting files.
 * It delegates the core file business logic to the provided [FileUseCases].
 *
 * @param permissionService The permission service.
 * @param fileUseCases The collection of use cases handling file logic.
 * @param registryUseCases The registry use cases used to record request telemetry.
 * @param notificationsUseCases The use cases saving a notification about every written entity.
 */
fun Route.fileRoutes(
    permissionService: PermissionService,
    fileUseCases: FileUseCases,
    registryUseCases: RegistryUseCases,
    notificationsUseCases: NotificationsUseCases
) {
    authenticate {
        route(path = URL.Files.path) {
            get {
                if (!call.validateTime()) return@get
                val userUuid = call.getUserUuid() ?: return@get
                val scope = call.getReadScope(permissionService = permissionService, permissionType = PermissionType.FILE) ?: return@get

                val queryMap = call.getQueryMap()
                val lastSyncUtc = queryMap[Query.LastSyncUtc.parameter]?.toInstant() ?: Instant.UNIX_EPOCH
                if (!call.validateLastSync(lastSyncUtc = lastSyncUtc)) return@get
                val cursorUtc = queryMap[Query.CursorUtc.parameter]?.toInstant()
                val cursorUuid = queryMap[Query.CursorUuid.parameter]?.toUuid()
                val pageSize = queryMap[Query.PageSize.parameter]?.toIntOrNull() ?: ServerConfigs.value.pageSize

                val files = call.getOrRespond(
                    outcome = fileUseCases.getFiles(
                        userUuid = userUuid.takeIf { scope == PermissionScope.MINE },
                        lastSyncUtc = lastSyncUtc,
                        cursorUtc = cursorUtc,
                        cursorUuid = cursorUuid,
                        pageSize = pageSize
                    ),
                    error = "Error getting files"
                ) ?: return@get
                call.respondSafely(status = HttpStatusCode.OK, message = files)
                Telemetry.info(tag = TAG, message = "Fetched ${files.size} files")
            }

            get(path = "/{uuid}") {
                if (!call.validateTime()) return@get

                val uuid = call.getParameters()["uuid"]?.toUuid() ?: run {
                    call.respondSafely(status = HttpStatusCode.BadRequest, message = "Invalid file uuid")
                    return@get
                }

                val file = call.getReadableFile(permissionService = permissionService, fileUseCases = fileUseCases, uuid = uuid) ?: return@get
                call.respondSafely(status = HttpStatusCode.OK, message = file)
                Telemetry.info(tag = TAG, message = "Fetched file $uuid")
            }

            get(path = "/{uuid}/content") {
                if (!call.validateTime()) return@get

                val uuid = call.getParameters()["uuid"]?.toUuid() ?: run {
                    call.respondSafely(status = HttpStatusCode.BadRequest, message = "Invalid file uuid")
                    return@get
                }

                val file = call.getReadableFile(permissionService = permissionService, fileUseCases = fileUseCases, uuid = uuid) ?: return@get
                if (file.deletedAt != null || file.size == null) {
                    call.respondSafely(status = HttpStatusCode.NotFound, message = "File content not found")
                    return@get
                }
                val content = call.getOrRespond(
                    outcome = fileUseCases.readFile(uuid = uuid),
                    notFound = "File content not found",
                    error = "Error reading file"
                ) ?: return@get

                call.response.header(
                    name = HttpHeaders.ContentDisposition,
                    value = ContentDisposition.Attachment.withParameter(key = ContentDisposition.Parameters.FileNameAsterisk, value = file.name).toString()
                )
                call.respondBytesWriter(
                    contentType = runCatching { ContentType.parse(value = file.contentType) }.getOrDefault(defaultValue = ContentType.Application.OctetStream),
                    status = HttpStatusCode.OK,
                    contentLength = file.size
                ) { content.copyAndClose(channel = this) }
                Telemetry.info(tag = TAG, message = "Downloaded file $uuid")
            }

            post {
                if (!call.validateRegistryHeaders()) return@post
                if (!call.validateTime()) return@post
                val userUuid = call.getUserUuid() ?: return@post
                val received = call.receive<FileMetadata>() ?: return@post
                val stored = call.getStored(outcome = fileUseCases.getFile(uuid = received.uuid), error = "Error getting file ${received.uuid}") { return@post }
                val file = received.copy(size = stored?.size?.takeIf { stored.checksum == received.checksum })
                val authorized = call.validateWrite(
                    permissionService = permissionService,
                    permissionType = PermissionType.FILE,
                    stored = stored != null,
                    unchanged = stored?.sameAs(other = file) == true,
                    storedDeleted = stored?.deletedAt != null,
                    deleted = file.deletedAt != null,
                    // A file is the user's own when that user owns it, both as stored and as received
                    mine = file.userUuid == userUuid && (stored == null || stored.userUuid == userUuid)
                )
                if (!authorized) return@post

                call.getOrRespond(outcome = fileUseCases.upsertFile(file = file), error = "Error upserting file") ?: return@post

                call.respondSafely(status = HttpStatusCode.OK, message = file)
                Telemetry.info(tag = TAG, message = "Upserted file ${file.uuid} for user $userUuid")

                call.saveNotification(
                    notificationsUseCases = notificationsUseCases,
                    entityType = EntityType.FILE,
                    entityUuid = file.uuid,
                    ownerUuid = file.userUuid
                )

                call.toRegistry(
                    entityType = EntityType.FILE,
                    entityUuid = file.uuid,
                    payload = encode(value = file),
                    change = Registry.Change.of(
                        stored = stored != null,
                        storedDeleted = stored?.deletedAt != null,
                        deleted = file.deletedAt != null
                    )
                )?.let { registryUseCases.upsertRegistry(registry = it) }
            }

            post(path = "/{uuid}/content") {
                if (!call.validateRegistryHeaders()) return@post
                if (!call.validateTime()) return@post
                val userUuid = call.getUserUuid() ?: return@post

                val uuid = call.getParameters()["uuid"]?.toUuid() ?: run {
                    call.respondSafely(status = HttpStatusCode.BadRequest, message = "Invalid file uuid")
                    return@post
                }

                val stored = call.getOrRespond(
                    outcome = fileUseCases.getFile(uuid = uuid),
                    notFound = "File not found",
                    error = "Error getting file"
                ) ?: return@post
                val mine = stored.userUuid == userUuid
                val access = call.getAccess(permissionService = permissionService) ?: return@post
                val scope = if (mine) PermissionScope.MINE else PermissionScope.ALL
                // The content must match the checksum of an authorized write, so creating or editing is enough
                val edits = access.permissions.grants(permissionType = PermissionType.FILE, action = PermissionAction.EDIT, scope = scope)
                val authorized = call.validatePermission(
                    permissionService = permissionService,
                    permissionType = PermissionType.FILE,
                    action = if (edits) PermissionAction.EDIT else PermissionAction.CREATE,
                    mine = mine
                )
                if (!authorized) return@post
                if (stored.deletedAt != null) {
                    call.respondSafely(status = HttpStatusCode.NotFound, message = "File is deleted")
                    return@post
                }

                val file = call.getOrRespond(
                    outcome = fileUseCases.uploadContent(uuid = uuid, content = call.receiveChannel()),
                    invalid = "The content does not match the checksum of the file",
                    notFound = "File not found",
                    conflict = "The file changed during the upload",
                    error = "Error uploading file"
                ) ?: return@post

                call.respondSafely(status = HttpStatusCode.OK, message = file)
                Telemetry.info(tag = TAG, message = "Uploaded file $uuid of ${file.size} bytes for user $userUuid")

                call.toRegistry(
                    entityType = EntityType.FILE,
                    entityUuid = file.uuid,
                    payload = encode(value = file),
                    change = Registry.Change.UPDATED
                )?.let { registryUseCases.upsertRegistry(registry = it) }
            }
        }
    }
}

/**
 * Gets the metadata of a file the user can read: its own, a public one, or any file when it reads all of them. Responds to the call when there is none or it cannot be read.
 *
 * @receiver [ApplicationCall] The context of the call.
 * @param permissionService The permission service.
 * @param fileUseCases The use cases getting the file.
 * @param uuid The file's unique identifier.
 * @return The file, or `null` once the failure was responded to.
 */
private suspend fun ApplicationCall.getReadableFile(permissionService: PermissionService, fileUseCases: FileUseCases, uuid: Uuid): FileMetadata? {
    val file = getOrRespond(
        outcome = fileUseCases.getFile(uuid = uuid),
        notFound = "File not found",
        error = "Error getting file"
    ) ?: return null
    val mine = file.public || file.userUuid == getUserUuid()
    return file.takeIf { validatePermission(permissionService = permissionService, permissionType = PermissionType.FILE, action = PermissionAction.READ, mine = mine) }
}

private const val TAG = "FileRoute"
