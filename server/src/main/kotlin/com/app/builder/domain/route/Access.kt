package com.app.builder.domain.route

import kotlin.time.Instant
import kotlin.uuid.Uuid
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.ApplicationCall
import io.ktor.server.auth.jwt.JWTPrincipal
import io.ktor.server.auth.principal
import io.ktor.server.request.httpMethod
import com.app.builder.core.locale.toInstant
import com.app.builder.core.security.toUuid
import com.app.builder.core.telemetry.Telemetry
import com.app.builder.data.http.Header
import com.app.builder.data.serializer.encodeToJson
import com.app.builder.domain.permission.PermissionAction
import com.app.builder.domain.permission.PermissionScope
import com.app.builder.domain.permission.PermissionService
import com.app.builder.domain.permission.PermissionType
import com.app.builder.domain.permission.UserAccess
import com.app.builder.domain.permission.grants
import com.app.builder.domain.permission.scope
import com.app.builder.domain.permission.writeAction
import com.app.builder.domain.usecase.Outcome
import com.auth0.jwt.interfaces.Payload

/**
 * Safely extracts the JWT payload from the authenticated [ApplicationCall].
 *
 * @receiver [ApplicationCall] The context of the call.
 * @return The [Payload] of the JWT token, or null if the principal is missing or invalid.
 */
internal fun ApplicationCall.getJwtPayload(): Payload? = principal<JWTPrincipal>()?.payload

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
 * Get the user's authorization state from [permissionService], so that changes apply before the access token expires.
 * Responds with 401 when the token is invalid or its user has no account, and with 500 when the account could not be loaded.
 *
 * @receiver [ApplicationCall] The context of the call.
 * @param permissionService The permission service.
 * @return The [UserAccess], or null once the failure was responded to.
 */
suspend fun ApplicationCall.getAccess(permissionService: PermissionService): UserAccess? {
    val userUuid = getUserUuid() ?: return null
    return getOrRespond(outcome = permissionService.get(userUuid = userUuid), rejected = "Invalid token", error = "Unable to get user access")
}

/**
 * Checks if the user is granted the [action] on the [permissionType], and responds to the call with 403 when not.
 * A row that is [mine] needs the action granted in [PermissionScope.MINE], and any other row needs it granted in [PermissionScope.ALL].
 * Permissions are taken from [permissionService] so that changes apply before the access token expires.
 * A deleted account is refused every `GET` call, and its other calls are accepted only when the request was made on the device before the account was deleted. This applies to every [action].
 *
 * @receiver [ApplicationCall] The context of the call.
 * @param permissionService The permission service.
 * @param permissionType The permission type.
 * @param action The action to check.
 * @param mine Whether the row the action is done on is one of the user's own.
 * @return `true` if the user is authorized, `false` otherwise.
 */
suspend fun ApplicationCall.validatePermission(
    permissionService: PermissionService,
    permissionType: PermissionType,
    action: PermissionAction,
    mine: Boolean = false
): Boolean {
    val access = getAccess(permissionService = permissionService) ?: return false
    val scope = if (mine) PermissionScope.MINE else PermissionScope.ALL
    val authorized = access.permissions.grants(permissionType = permissionType, action = action, scope = scope) && isActiveOrDraining(deletedAt = access.deletedAt)
    if (!authorized) respondSafely(status = HttpStatusCode.Forbidden, message = "Not authorized to $action $permissionType")
    return authorized
}

/**
 * Gets the scope in which the user can read the rows of a [permissionType]: every row or only its own.
 * Responds to the call with 403 when the user can read none, or when its account is deleted and the call is not one a deleted account can still make.
 *
 * @receiver [ApplicationCall] The context of the call.
 * @param permissionService The permission service.
 * @param permissionType The permission type.
 * @param own Whether the user can read its own rows even when [PermissionAction.READ] is not granted. The scope is then [PermissionScope.MINE].
 * @return The scope, or `null` when the call was refused and already responded to.
 */
suspend fun ApplicationCall.getReadScope(
    permissionService: PermissionService,
    permissionType: PermissionType,
    own: Boolean = false
): PermissionScope? {
    val access = getAccess(permissionService = permissionService) ?: return null
    val scope = access.permissions.scope(permissionType = permissionType, action = PermissionAction.READ) ?: PermissionScope.MINE.takeIf { own }
    val authorized = scope != null && isActiveOrDraining(deletedAt = access.deletedAt)
    if (!authorized) respondSafely(status = HttpStatusCode.Forbidden, message = "Not authorized to ${PermissionAction.READ} $permissionType")
    return scope.takeIf { authorized }
}

/**
 * Checks if the user is granted the action needed to write a row, and responds to the call with 403 when not.
 * The action needed (create, edit, delete or restore) is worked out by [writeAction] from the stored row and the row being written.
 *
 * @receiver [ApplicationCall] The context of the call.
 * @param permissionService The permission service.
 * @param permissionType The permission type of the row.
 * @param stored Whether a row with the same identifier is already stored.
 * @param unchanged Whether the stored row has the same values as the row being written.
 * @param storedDeleted Whether the stored row is marked as deleted.
 * @param deleted Whether the row being written is marked as deleted.
 * @param mine Whether the row is one of the user's own, both in its stored version and in the version being written.
 * @return `true` if the user is authorized, `false` otherwise.
 */
suspend fun ApplicationCall.validateWrite(
    permissionService: PermissionService,
    permissionType: PermissionType,
    stored: Boolean,
    unchanged: Boolean,
    storedDeleted: Boolean,
    deleted: Boolean,
    mine: Boolean = false
): Boolean = validatePermission(
    permissionService = permissionService,
    permissionType = permissionType,
    action = writeAction(permissionType = permissionType, stored = stored, unchanged = unchanged, storedDeleted = storedDeleted, deleted = deleted),
    mine = mine
)

/**
 * Gets the row that is already stored, before a write replaces it, from the [outcome] of loading it. Responds to the call with an error when loading failed.
 *
 * @receiver [ApplicationCall] The context of the call.
 * @param outcome The outcome of loading the row.
 * @param error The message responded when the row could not be loaded.
 * @param onFailure Called after the error was responded, and must leave the route.
 * @return The stored row, or `null` when no row is stored yet.
 */
suspend inline fun <T> ApplicationCall.getStored(outcome: Outcome<T>, error: String, onFailure: () -> Nothing): T? = when (outcome) {
    is Outcome.Success -> outcome.data
    Outcome.NotFound -> null
    is Outcome.Failure -> {
        getOrRespond(outcome = outcome, error = error)
        onFailure()
    }
}

/**
 * Checks that the caller's account is active, or that it is deleted and the call is one a deleted account can still make. Responds to the call with 403 otherwise.
 * A deleted account can still make a call that is not a `GET` and was made on the device before the account was deleted.
 *
 * @receiver [ApplicationCall] The context of the call.
 * @param permissionService The permission service.
 * @return `true` if the account is active or the call is one a deleted account can still make, `false` otherwise.
 */
suspend fun ApplicationCall.validateActiveOrDraining(permissionService: PermissionService): Boolean {
    val access = getAccess(permissionService = permissionService) ?: return false
    val active = isActiveOrDraining(deletedAt = access.deletedAt)
    if (!active) respondSafely(status = HttpStatusCode.Forbidden, message = "Account is deleted")
    return active
}

/**
 * Checks that the caller can do an [action] on a row of a [permissionType] owned by [ownerUuid], responding to the call when it cannot.
 * The caller's own rows need no permission, only what [validateActiveOrDraining] checks. The rows of any other user also need the [action] granted in [PermissionScope.ALL].
 *
 * @receiver [ApplicationCall] The context of the call.
 * @param permissionService The permission service.
 * @param ownerUuid The UUID of the user who owns the row.
 * @param permissionType The permission type of the row.
 * @param action The action required for the rows of any other user.
 * @return `true` if the caller is authorized, `false` otherwise.
 */
suspend fun ApplicationCall.validateOwnerOrPermission(
    permissionService: PermissionService,
    ownerUuid: Uuid,
    permissionType: PermissionType,
    action: PermissionAction
): Boolean {
    val userUuid = getUserUuid() ?: return false
    return when (ownerUuid) {
        userUuid -> validateActiveOrDraining(permissionService = permissionService)
        else -> validatePermission(permissionService = permissionService, permissionType = permissionType, action = action)
    }
}

/**
 * Checks if the account is active, or if the call is one an account deleted at [deletedAt] can still make. A `GET` call never is. Any other call is only when it was made on the device before the deletion, as its request time header tells.
 *
 * @receiver [ApplicationCall] The context of the call.
 * @param deletedAt When the account was deleted, or `null` while it is active.
 * @return `true` if the account is active or the call was made before its deletion, `false` otherwise.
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
suspend fun ApplicationCall.validateActive(permissionService: PermissionService): Boolean {
    val access = getAccess(permissionService = permissionService) ?: return false
    return (access.deletedAt == null).also {
        if (!it) respondSafely(status = HttpStatusCode.Forbidden, message = "Account is deleted")
    }
}

/**
 * Checks if this row has the same values as [other]. Timestamps are compared to the millisecond, and `receivedAt` is ignored.
 *
 * @receiver The row to compare.
 * @param other The row to compare with.
 * @return `true` if both rows have the same values, `false` otherwise.
 */
internal inline fun <reified T> T.sameAs(other: T): Boolean {
    val row = encodeToJson(value = this)?.comparable() ?: return false
    return row == encodeToJson(value = other)?.comparable()
}

/**
 * Gets the values of an encoded row that are used to compare it with another row: every field except `receivedAt`, with each timestamp cut to the millisecond.
 *
 * @receiver The encoded row.
 * @return The values by field name, or `null` when the row was not encoded as an object.
 */
internal fun JsonElement.comparable(): Map<String, JsonElement>? = (this as? JsonObject)
    ?.filterKeys { it != "receivedAt" }
    ?.mapValues { [_, value] -> (value as? JsonPrimitive)?.takeIf { it.isString }?.content?.toInstant()?.let { JsonPrimitive(value = it.toEpochMilliseconds()) } ?: value }

private const val TAG = "Route"
