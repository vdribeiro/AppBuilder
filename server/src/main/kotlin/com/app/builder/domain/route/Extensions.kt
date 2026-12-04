package com.app.builder.domain.route

import java.util.TreeMap
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Instant
import kotlin.uuid.Uuid
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.ApplicationCall
import io.ktor.server.auth.jwt.JWTPrincipal
import io.ktor.server.auth.principal
import io.ktor.server.request.httpMethod
import io.ktor.server.request.receive
import io.ktor.server.response.respond
import com.app.builder.core.config.ServerConfigs
import com.app.builder.core.flow.runSuspendCatching
import com.app.builder.core.locale.UNIX_EPOCH
import com.app.builder.core.locale.now
import com.app.builder.core.locale.toInstant
import com.app.builder.core.platform.Env
import com.app.builder.core.platform.OS
import com.app.builder.core.security.toUuid
import com.app.builder.core.telemetry.Telemetry
import com.app.builder.data.http.Header
import com.app.builder.domain.EntityType
import com.app.builder.domain.Permission
import com.app.builder.domain.Registry
import com.app.builder.domain.grants
import com.app.builder.domain.permission.PermissionService
import com.app.builder.domain.permission.UserAccess
import com.app.builder.domain.permission.getAccess
import com.app.builder.domain.usecase.Outcome
import com.auth0.jwt.interfaces.Payload

/**
 * Safely responds to the HTTP request with the provided [message].
 *
 * @receiver [ApplicationCall] The context of the call.
 * @param status The HTTP status code to respond with.
 * @param message The response body to serialize.
 */
suspend inline fun <reified T: Any> ApplicationCall.respondSafely(status: HttpStatusCode, message: T) = runSuspendCatching {
    respond(status = status, message = message)
}.onFailure {
    Telemetry.error(tag = "Route", message = "Unable to respond", throwable = it)
}.getOrNull()

/**
 * Unwraps a successful [outcome], or responds to the call with the status code of its failure and the matching message.
 *
 * @receiver [ApplicationCall] The context of the call.
 * @param outcome The outcome of the use case.
 * @param invalid The response body for 400 Bad Request [Outcome.Invalid].
 * @param rejected The response body for 401 Unauthorized [Outcome.Rejected].
 * @param notFound The response body for 404 Not Found [Outcome.NotFound].
 * @param conflict The response body for 409 Conflict [Outcome.Conflict].
 * @param error The response body for 500 Internal Server Error [Outcome.Error].
 * @return The data of a successful [outcome], or `null` once the failure was responded to.
 */
suspend fun <T: Any> ApplicationCall.getOrRespond(
    outcome: Outcome<T>,
    invalid: String = "Invalid request",
    rejected: String = "Unauthorized",
    notFound: String = "Not found",
    conflict: String = "Conflict",
    error: String = "Internal server error",
): T? {
    when (outcome) {
        is Outcome.Success -> return outcome.data
        Outcome.Invalid -> respondFailure(status = HttpStatusCode.BadRequest, message = invalid)
        Outcome.Rejected -> respondFailure(status = HttpStatusCode.Unauthorized, message = rejected)
        Outcome.NotFound -> respondFailure(status = HttpStatusCode.NotFound, message = notFound)
        Outcome.Conflict -> respondFailure(status = HttpStatusCode.Conflict, message = conflict)
        Outcome.Error -> respondFailure(status = HttpStatusCode.InternalServerError, message = error)
    }
    return null
}

/**
 * Logs a failed call to telemetry and responds to it with [status] and [message].
 *
 * @receiver [ApplicationCall] The context of the call.
 * @param T The type of the response body.
 * @param status The HTTP status code of the failure.
 * @param message The response body to serialize.
 */
suspend inline fun <reified T: Any> ApplicationCall.respondFailure(status: HttpStatusCode, message: T) {
    Telemetry.error(tag = "Route", message = "Responding ${status.value} to ${request.httpMethod.value} ${request.local.uri}: $message")
    respondSafely(status = status, message = message)
}

/**
 * Safely receives and deserializes the HTTP request body.
 * If the process fails, logs the request method and path to telemetry, and responds with a 400 Bad Request.
 * The exception itself is not logged: its message quotes the request body, which can hold secrets such as passwords or tokens.
 *
 * @receiver [ApplicationCall] The context of the call.
 * @param T The expected type to deserialize the request body into.
 * @return [T] The deserialized object, or null if deserialization fails.
 */
suspend inline fun <reified T: Any> ApplicationCall.receive(): T? = runSuspendCatching {
    receive<T>()
}.onFailure {
    Telemetry.error(tag = "Route", message = "Unable to process ${request.httpMethod.value} ${request.local.uri}")
    respondSafely(status = HttpStatusCode.BadRequest, message = "Invalid request payload")
}.getOrNull()

/**
 * Extracts the parameters safely from the HTTP request.
 * Logs an error to telemetry if the process fails and responds with a 400 Bad Request.
 *
 * @receiver [ApplicationCall] The context of the call.
 * @return A [Map] where each key is associated with its joined values.
 */
suspend fun ApplicationCall.getParameters(): Map<String, String> = runCatching {
    parameters.entries().associate { (key, values) -> key to values.joinToString(separator = ",") }
}.onFailure {
    Telemetry.error(tag = TAG, message = "Unable to get parameters map", throwable = it)
    respondSafely(status = HttpStatusCode.BadRequest, message = "Invalid parameters")
}.getOrDefault(defaultValue = emptyMap())

/**
 * Extracts the query map safely from the HTTP request.
 * Logs an error to telemetry if the process fails.
 *
 * @receiver [ApplicationCall] The context of the call.
 * @return A [Map] where each key is associated with its joined values.
 */
fun ApplicationCall.getQueryMap(): Map<String, String> = runCatching {
    request.queryParameters.entries().associate { (key, values) ->
        key to values.joinToString(separator = ",")
    }
}.onFailure {
    Telemetry.error(tag = TAG, message = "Unable to get query map", throwable = it)
}.getOrDefault(defaultValue = emptyMap())

/**
 * Extracts the header map safely from the HTTP request.
 * Logs an error to telemetry if the process fails.
 *
 * @receiver [ApplicationCall] The context of the call.
 * @return A [Map] with case-insensitive keys where each key is associated with its joined values.
 */
fun ApplicationCall.getHeaderMap(): Map<String, String> = runCatching {
    request.headers.entries().associateTo(destination = TreeMap(String.CASE_INSENSITIVE_ORDER)) { (key, values) ->
        key to values.joinToString(separator = ",")
    }
}.onFailure {
    Telemetry.error(tag = TAG, message = "Unable to get header map", throwable = it)
}.getOrDefault(defaultValue = emptyMap())

/**
 * Validates the request time against the server time.
 * Rejects the request with 400 if the timestamp is further in the future than [ServerConfigs.timestampFutureTolerance].
 *
 * @receiver [ApplicationCall] The context of the call.
 * @param skip Whether validation is skipped.
 * @return `true` if the time is valid, `false` otherwise.
 */
suspend fun ApplicationCall.validateTime(skip: Boolean = Env.developmentMode): Boolean = runCatching {
    if (skip) return@runCatching true
    val headerMap = getHeaderMap()
    val requestUtc = headerMap[Header.RequestUtc.header]?.toInstant() ?: error("Request time is missing")
    val requestSentUtc = headerMap[Header.RequestSentUtc.header]?.toInstant() ?: error("Request sent time is missing")
    val future = now() + ServerConfigs.value.timestampFutureTolerance.milliseconds
    if (requestUtc > future || requestSentUtc > future) error("Time is in the future")
    true
}.onFailure {
    Telemetry.error(tag = TAG, message = "Invalid time", throwable = it)
    respondSafely(status = HttpStatusCode.BadRequest, message = "Invalid time")
}.getOrDefault(defaultValue = false)

/**
 * Validates that a delta sync watermark is within [ServerConfigs.tombstoneRetention], since the deleted rows stored before it may already be purged.
 * Responds with [HttpStatusCode.Gone] when it is older.
 *
 * @receiver [ApplicationCall] The context of the call.
 * @param lastSyncUtc The watermark of the delta sync, or [Instant.UNIX_EPOCH] for a full sync.
 * @return `true` if the sync may proceed, `false` once the response has been sent.
 */
suspend fun ApplicationCall.validateLastSync(lastSyncUtc: Instant): Boolean {
    if (lastSyncUtc == Instant.UNIX_EPOCH || lastSyncUtc >= now() - ServerConfigs.value.tombstoneRetention.milliseconds) return true
    respondSafely(status = HttpStatusCode.Gone, message = "Last sync is older than the tombstone retention")
    return false
}

/**
 * Safely extracts the JWT payload from the authenticated [ApplicationCall].
 *
 * @receiver [ApplicationCall] The context of the call.
 * @return The [Payload] of the JWT token, or null if the principal is missing or invalid.
 */
private fun ApplicationCall.getJwtPayload(): Payload? = principal<JWTPrincipal>()?.payload

/**
 * Get the user UUID from the JWT payload.
 * Logs an error to telemetry if the process fails.
 *
 * @receiver [ApplicationCall] The context of the call.
 * @return [Uuid] The user UUID, or null if it fails.
 */
suspend fun ApplicationCall.getUserUuid(): Uuid? = runCatching {
    getJwtPayload()!!.subject.toUuid()!!
}.onFailure {
    Telemetry.error(tag = TAG, message = "Unable to get user uuid", throwable = it)
    respondSafely(status = HttpStatusCode.Unauthorized, message = "Invalid token")
}.getOrNull()

/**
 * Get the user's authorization state, preferring [permissionService] so that changes apply before the access token expires, and falling back to the JWT claim when the user is not cached.
 * Logs an error to telemetry if the process fails.
 *
 * @receiver [ApplicationCall] The context of the call.
 * @param permissionService The permission service.
 * @return The [UserAccess], or null if it fails.
 */
suspend fun ApplicationCall.getAccess(permissionService: PermissionService): UserAccess? = runSuspendCatching {
    val userUuid = getUserUuid() ?: return null
    permissionService.get(userUuid = userUuid) ?: getJwtPayload()!!.getAccess()!!
}.onFailure {
    Telemetry.error(tag = TAG, message = "Unable to get user access", throwable = it)
    respondSafely(status = HttpStatusCode.Unauthorized, message = "Invalid token")
}.getOrNull()

/**
 * Checks if the user has the required [permission] for the [entityType], responding to the call when they do not.
 * Permissions are taken from [permissionService] so that changes apply before the access token expires, falling back to the token claim when the user is not cached.
 * A deleted account is also narrowed to draining what it already had: `GET` calls are refused outright, and any other call is accepted only when the action predates the deletion, whichever [permission] it checks.
 *
 * @receiver [ApplicationCall] The context of the call.
 * @param permissionService The permission service.
 * @param entityType The entity type.
 * @param permission The permission.
 * @return `true` if the user is authorized, `false` otherwise.
 */
suspend fun ApplicationCall.validatePermission(
    permissionService: PermissionService,
    entityType: EntityType,
    permission: Permission
): Boolean = runSuspendCatching {
    val access = getAccess(permissionService = permissionService)!!
    val granted = access.permissions.grants(entityType = entityType, permission = permission)
    (granted && isActiveOrDraining(deletedAt = access.deletedAt)).also {
        if (!it) respondSafely(status = HttpStatusCode.Forbidden, message = "Not authorized to $permission $entityType")
    }
}.onFailure {
    Telemetry.error(tag = TAG, message = "Unable to check permissions", throwable = it)
    respondSafely(status = HttpStatusCode.Forbidden, message = "Not authorized to $permission $entityType")
}.getOrDefault(defaultValue = false)

/**
 * Checks that the caller's account is active or draining what it already had, responding to the call when it is neither.
 * A deleted account is draining when the call is not a `GET` and the action predates the deletion.
 *
 * @receiver [ApplicationCall] The context of the call.
 * @param permissionService The permission service.
 * @return `true` if the account is active or draining, `false` otherwise.
 */
suspend fun ApplicationCall.validateActiveOrDraining(permissionService: PermissionService): Boolean = runSuspendCatching {
    isActiveOrDraining(deletedAt = getAccess(permissionService = permissionService)!!.deletedAt).also {
        if (!it) respondSafely(status = HttpStatusCode.Forbidden, message = "Account is deleted")
    }
}.onFailure {
    Telemetry.error(tag = TAG, message = "Unable to check the account state", throwable = it)
    respondSafely(status = HttpStatusCode.Forbidden, message = "Account is deleted")
}.getOrDefault(defaultValue = false)

/**
 * Checks that the caller can access a row of [entityType] owned by [ownerUuid], responding to the call when it cannot.
 * The caller's own rows only require its account to be active or draining, while the rows of any other user also require [permission].
 *
 * @receiver [ApplicationCall] The context of the call.
 * @param permissionService The permission service.
 * @param ownerUuid The UUID of the user who owns the row.
 * @param entityType The entity type of the row.
 * @param permission The permission required for the rows of any other user.
 * @return `true` if the caller is authorized, `false` otherwise.
 */
suspend fun ApplicationCall.validateOwnerOrPermission(
    permissionService: PermissionService,
    ownerUuid: Uuid,
    entityType: EntityType,
    permission: Permission
): Boolean {
    val userUuid = getUserUuid() ?: return false
    return when (ownerUuid) {
        userUuid -> validateActiveOrDraining(permissionService = permissionService)
        else -> validatePermission(permissionService = permissionService, entityType = entityType, permission = permission)
    }
}

/**
 * Checks if the call is one an account deleted at [deletedAt] can still make: `GET` calls never are, and any other call only when the action predates the deletion.
 *
 * @receiver [ApplicationCall] The context of the call.
 * @param deletedAt When the account was deleted, or `null` while it is active.
 * @return `true` if the account is active or the call predates its deletion, `false` otherwise.
 */
private fun ApplicationCall.isActiveOrDraining(deletedAt: Instant?): Boolean = when {
    deletedAt == null -> true
    request.httpMethod == HttpMethod.Get -> false
    else -> getHeaderMap()[Header.RequestUtc.header]?.toInstant()?.let { it <= deletedAt } == true
}

/**
 * Checks that the caller's account has not been deleted, responding to the call when it has.
 *
 * @receiver [ApplicationCall] The context of the call.
 * @param permissionService The permission service.
 * @return `true` if the account is still active, `false` otherwise.
 */
suspend fun ApplicationCall.validateActive(permissionService: PermissionService): Boolean = runSuspendCatching {
    (getAccess(permissionService = permissionService)!!.deletedAt == null).also {
        if (!it) respondSafely(status = HttpStatusCode.Forbidden, message = "Account is deleted")
    }
}.onFailure {
    Telemetry.error(tag = TAG, message = "Unable to check the account state", throwable = it)
    respondSafely(status = HttpStatusCode.Forbidden, message = "Account is deleted")
}.getOrDefault(defaultValue = false)

/**
 * Records a registry entry for the current request, sourcing client and device metadata from the request headers and the authenticated user's UUID from the JWT payload.
 * This is best-effort telemetry, not a business invariant: it never touches the response, and any failure (missing header, unparseable value, unauthenticated call) is only logged.
 *
 * @receiver [ApplicationCall] The context of the call.
 * @param entityType The type of entity targeted by the request.
 * @param entityUuid The unique identifier of the entity targeted by the request, if any.
 * @param userUuid The optional user unique identifier.
 * @param payload The request payload to record, if any.
 * @return The [Registry] describing this call, or `null` if it could not be built.
 */
fun ApplicationCall.toRegistry(
    entityType: EntityType,
    entityUuid: Uuid? = null,
    userUuid: Uuid? = null,
    payload: String? = null
): Registry? = runCatching {
    val headerMap = getHeaderMap()
    Registry(
        requestUuid = headerMap[Header.RequestUuid.header]?.toUuid() ?: error("Request uuid is missing"),
        requestType = request.httpMethod.value,
        requestUtc = headerMap[Header.RequestUtc.header]?.toInstant() ?: error("Request time is missing"),
        requestSentUtc = headerMap[Header.RequestSentUtc.header]?.toInstant() ?: error("Request sent time is missing"),
        userUuid = userUuid ?: getJwtPayload()?.subject?.toUuid() ?: error("User uuid is missing"),
        appVersion = headerMap[Header.AppVersion.header] ?: error("App version is missing"),
        os = headerMap[Header.Os.header]?.let { OS.fromString(value = it) } ?: error("Os is missing"),
        osVersion = headerMap[Header.OsVersion.header] ?: error("Os version is missing"),
        brand = headerMap[Header.Brand.header] ?: error("Brand is missing"),
        model = headerMap[Header.Model.header] ?: error("Model is missing"),
        deviceUuid = headerMap[Header.DeviceUuid.header]?.toUuid() ?: error("Device uuid is missing"),
        entityUuid = entityUuid,
        entityType = entityType,
        payload = payload
    )
}.onFailure {
    Telemetry.error(tag = TAG, message = "Unable to map to registry", throwable = it)
}.getOrNull()

private const val TAG = "Route"
