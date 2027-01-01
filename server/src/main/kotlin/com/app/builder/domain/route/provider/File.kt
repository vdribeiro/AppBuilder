package com.app.builder.domain.route.provider

import kotlin.time.Instant
import kotlin.uuid.Uuid
import kotlinx.coroutines.cancelChildren
import kotlinx.coroutines.channels.ReceiveChannel
import kotlinx.coroutines.supervisorScope
import kotlinx.io.readString
import io.ktor.http.ContentDisposition
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.cio.MultipartEvent
import io.ktor.http.cio.parseMultipart
import io.ktor.server.application.ApplicationCall
import io.ktor.server.auth.authenticate
import io.ktor.server.request.header
import io.ktor.server.request.receiveChannel
import io.ktor.server.response.header
import io.ktor.server.response.respondBytesWriter
import io.ktor.server.routing.Route
import io.ktor.server.routing.get
import io.ktor.server.routing.post
import io.ktor.server.routing.route
import io.ktor.utils.io.ByteReadChannel
import io.ktor.utils.io.copyAndClose
import io.ktor.utils.io.readBuffer
import com.app.builder.core.config.ServerConfigs
import com.app.builder.core.coroutine.runSuspendCatching
import com.app.builder.core.locale.UNIX_EPOCH
import com.app.builder.core.locale.toInstant
import com.app.builder.core.security.toUuid
import com.app.builder.core.telemetry.Telemetry
import com.app.builder.data.http.Query
import com.app.builder.data.http.URL
import com.app.builder.data.serializer.decode
import com.app.builder.data.serializer.encode
import com.app.builder.domain.EntityType
import com.app.builder.domain.file.FileMetadata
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
import com.app.builder.domain.route.isMultipart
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

                call.receiveFile { received, content ->
                    val stored = call.getStored(outcome = fileUseCases.getFile(uuid = received.uuid), error = "Error getting file ${received.uuid}") { return@receiveFile }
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
                    if (!authorized) return@receiveFile

                    val saved = call.getOrRespond(
                        outcome = fileUseCases.upsertFile(file = file, content = content),
                        invalid = "The content is missing or does not match the checksum of the file",
                        error = "Error upserting file"
                    ) ?: return@receiveFile

                    call.respondSafely(status = HttpStatusCode.OK, message = saved)
                    Telemetry.info(tag = TAG, message = "Upserted file ${saved.uuid} for user $userUuid")

                    call.saveNotification(
                        notificationsUseCases = notificationsUseCases,
                        entityType = EntityType.FILE,
                        entityUuid = saved.uuid,
                        ownerUuid = saved.userUuid
                    )

                    call.toRegistry(
                        entityType = EntityType.FILE,
                        entityUuid = saved.uuid,
                        payload = encode(value = saved),
                        change = Registry.Change.of(
                            stored = stored != null,
                            storedDeleted = stored?.deletedAt != null,
                            deleted = saved.deletedAt != null
                        )
                    )?.let { registryUseCases.upsertRegistry(registry = it) }
                }
            }
        }
    }
}

/**
 * Receives a file, sent alone as JSON or followed by its content in a multipart body: the JSON in the first part, the bytes in the second.
 * Responds with a 400 Bad Request when the file can't be read.
 *
 * @receiver [ApplicationCall] The context of the call.
 * @param block Handles the file and its content, which is `null` when it was not sent and can only be read while [block] runs.
 */
private suspend fun ApplicationCall.receiveFile(block: suspend (FileMetadata, ByteReadChannel?) -> Unit) {
    if (!isMultipart()) {
        receive<FileMetadata>()?.let { block(it, null) }
        return
    }

    supervisorScope {
        try {
            val [file, content] = runSuspendCatching {
                val parts = parseMultipart(
                    input = receiveChannel(),
                    contentType = request.header(name = HttpHeaders.ContentType).orEmpty(),
                    contentLength = null
                )
                val metadata = parts.receivePart() ?: error(message = "The file is missing")
                val json = metadata.body.readBuffer(max = ServerConfigs.value.maxBodySize).readString()
                metadata.releaseSuspend()
                val file = decode<FileMetadata>(value = json) ?: error(message = "The file is invalid")
                file to parts.receivePart()?.body
            }.getOrElse {
                Telemetry.error(tag = TAG, message = "Unable to process the parts of a file")
                respondSafely(status = HttpStatusCode.BadRequest, message = "Invalid request payload")
                return@supervisorScope
            }
            block(file, content)
        } finally {
            coroutineContext.cancelChildren()
        }
    }
}

/**
 * Receives the next part of a multipart body, skipping what is around the parts.
 *
 * @receiver The events of the body.
 * @return The part, or `null` when there are no more.
 */
private suspend fun ReceiveChannel<MultipartEvent>.receivePart(): MultipartEvent.MultipartPart? {
    for (event in this) {
        if (event is MultipartEvent.MultipartPart) return event
        event.releaseSuspend()
    }
    return null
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
