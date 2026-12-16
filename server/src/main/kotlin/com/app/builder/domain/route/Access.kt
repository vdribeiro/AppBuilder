package com.app.builder.domain.route

import kotlin.time.Instant
import kotlin.uuid.Uuid
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.ApplicationCall
import io.ktor.server.auth.jwt.JWTPrincipal
import io.ktor.server.auth.principal
import io.ktor.server.request.httpMethod
import com.app.builder.core.locale.toInstant
import com.app.builder.core.platform.Env
import com.app.builder.core.security.toUuid
import com.app.builder.core.telemetry.Telemetry
import com.app.builder.data.http.Header
import com.app.builder.domain.Permission
import com.app.builder.domain.PermissionType
import com.app.builder.domain.grants
import com.app.builder.domain.permission.PermissionService
import com.app.builder.domain.permission.UserAccess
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
 * Checks if the user has the required [permission] for the [permissionType], responding to the call when they do not.
 * Permissions are taken from [permissionService] so that changes apply before the access token expires.
 * A deleted account is also narrowed to draining what it already had: `GET` calls are refused outright, and any other call is accepted only when the action predates the deletion, whichever [permission] it checks.
 *
 * @receiver [ApplicationCall] The context of the call.
 * @param permissionService The permission service.
 * @param permissionType The permission type.
 * @param permission The permission.
 * @return `true` if the user is authorized, `false` otherwise.
 */
suspend fun ApplicationCall.validatePermission(
    permissionService: PermissionService,
    permissionType: PermissionType,
    permission: Permission
): Boolean {
    val access = getAccess(permissionService = permissionService) ?: return false
    val authorized = access.permissions.grants(permissionType = permissionType, permission = permission) && isActiveOrDraining(deletedAt = access.deletedAt)
    if (!authorized) respondSafely(status = HttpStatusCode.Forbidden, message = "Not authorized to $permission $permissionType")
    return authorized
}

/**
 * Checks that the caller's account is active or draining what it already had, responding to the call when it is neither.
 * A deleted account is draining when the call is not a `GET` and the action predates the deletion.
 *
 * @receiver [ApplicationCall] The context of the call.
 * @param permissionService The permission service.
 * @return `true` if the account is active or draining, `false` otherwise.
 */
suspend fun ApplicationCall.validateActiveOrDraining(permissionService: PermissionService): Boolean {
    val access = getAccess(permissionService = permissionService) ?: return false
    val active = isActiveOrDraining(deletedAt = access.deletedAt)
    if (!active) respondSafely(status = HttpStatusCode.Forbidden, message = "Account is deleted")
    return active
}

/**
 * Checks that the caller can access a row granted by [permissionType] owned by [ownerUuid], responding to the call when it cannot.
 * The caller's own rows only require its account to be active or draining, while the rows of any other user also require [permission].
 *
 * @receiver [ApplicationCall] The context of the call.
 * @param permissionService The permission service.
 * @param ownerUuid The UUID of the user who owns the row.
 * @param permissionType The permission type granting access to the row.
 * @param permission The permission required for the rows of any other user.
 * @return `true` if the caller is authorized, `false` otherwise.
 */
suspend fun ApplicationCall.validateOwnerOrPermission(
    permissionService: PermissionService,
    ownerUuid: Uuid,
    permissionType: PermissionType,
    permission: Permission
): Boolean {
    val userUuid = getUserUuid() ?: return false
    return when (ownerUuid) {
        userUuid -> validateActiveOrDraining(permissionService = permissionService)
        else -> validatePermission(permissionService = permissionService, permissionType = permissionType, permission = permission)
    }
}

/**
 * Checks that the caller can change the account of the user with [userUuid] as far as the super user is concerned, responding to the call when it cannot.
 * The account of the super user can only be changed by the super user.
 *
 * @receiver [ApplicationCall] The context of the call.
 * @param userUuid The UUID of the user whose account the call changes.
 * @return `true` if [userUuid] is not the super user or the caller is the super user, `false` otherwise.
 */
suspend fun ApplicationCall.validateSuperUserChange(userUuid: Uuid): Boolean {
    val callerUuid = getUserUuid() ?: return false
    if (userUuid == callerUuid || userUuid != Env.adminUuid?.toUuid()) return true
    respondFailure(status = HttpStatusCode.Forbidden, message = "Not authorized to change the account of the super user")
    return false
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
suspend fun ApplicationCall.validateActive(permissionService: PermissionService): Boolean {
    val access = getAccess(permissionService = permissionService) ?: return false
    return (access.deletedAt == null).also {
        if (!it) respondSafely(status = HttpStatusCode.Forbidden, message = "Account is deleted")
    }
}

private const val TAG = "Route"
