package com.app.builder.domain.route

import kotlin.time.Instant
import kotlin.uuid.Uuid
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.ApplicationCall
import io.ktor.server.request.httpMethod
import com.app.builder.core.locale.toInstant
import com.app.builder.core.platform.OS
import com.app.builder.core.security.toUuid
import com.app.builder.core.telemetry.Telemetry
import com.app.builder.data.http.Header
import com.app.builder.domain.EntityType
import com.app.builder.domain.registry.Registry

/**
 * Checks that the request carries every registry header with a valid value, responding with 400 when it does not.
 * Routes that record a write call it before writing, so a write is never stored without its registry entry.
 *
 * @receiver [ApplicationCall] The context of the call.
 * @return `true` if every registry header is present and valid, `false` otherwise.
 */
suspend fun ApplicationCall.validateRegistryHeaders(): Boolean = runCatching { getRegistryHeaders() }
    .onFailure { Telemetry.error(tag = TAG, message = "Refused a request without valid registry headers: ${it.message}") }
    .isSuccess
    .also { if (!it) respondSafely(status = HttpStatusCode.BadRequest, message = "Missing or invalid registry headers") }

/**
 * Records a registry entry for the current request, sourcing client and device metadata from the request headers and the authenticated user's UUID from the JWT payload.
 * It never touches the response: any failure (missing header, unparseable value, unauthenticated call) is only logged. Routes that record a write should call [validateRegistryHeaders] before writing.
 *
 * @receiver [ApplicationCall] The context of the call.
 * @param entityType The type of entity targeted by the request.
 * @param entityUuid The unique identifier of the entity targeted by the request, if any.
 * @param userUuid The optional user unique identifier.
 * @param payload The request payload to record, if any.
 * @param change What the request did to the entity it targets, if it writes one.
 * @return The [Registry] describing this call, or `null` if it could not be built.
 */
fun ApplicationCall.toRegistry(
    entityType: EntityType,
    entityUuid: Uuid? = null,
    userUuid: Uuid? = null,
    payload: String? = null,
    change: Registry.Change? = null
): Registry? = runCatching {
    val headers = getRegistryHeaders()
    Registry(
        requestUuid = headers.requestUuid,
        requestType = request.httpMethod.value,
        requestUtc = headers.requestUtc,
        requestSentUtc = headers.requestSentUtc,
        userUuid = userUuid ?: getJwtPayload()?.subject?.toUuid() ?: error("User uuid is missing"),
        appVersion = headers.appVersion,
        os = headers.os,
        osVersion = headers.osVersion,
        brand = headers.brand,
        model = headers.model,
        deviceUuid = headers.deviceUuid,
        entityUuid = entityUuid,
        entityType = entityType,
        payload = payload,
        change = change
    )
}.onFailure {
    Telemetry.error(tag = TAG, message = "Unable to map to registry", throwable = it)
}.getOrNull()

/**
 * Reads the registry headers of the request.
 *
 * @receiver [ApplicationCall] The context of the call.
 * @return The [RegistryHeaders] of the request.
 * @throws IllegalStateException naming the first header that is missing or invalid.
 */
private fun ApplicationCall.getRegistryHeaders(): RegistryHeaders {
    val headerMap = getHeaderMap()
    return RegistryHeaders(
        requestUuid = headerMap[Header.RequestUuid.header]?.toUuid() ?: error("Request uuid is missing"),
        requestUtc = headerMap[Header.RequestUtc.header]?.toInstant() ?: error("Request time is missing"),
        requestSentUtc = headerMap[Header.RequestSentUtc.header]?.toInstant() ?: error("Request sent time is missing"),
        appVersion = headerMap[Header.AppVersion.header] ?: error("App version is missing"),
        os = headerMap[Header.Os.header]?.let { OS.fromString(value = it) } ?: error("Os is missing"),
        osVersion = headerMap[Header.OsVersion.header] ?: error("Os version is missing"),
        brand = headerMap[Header.Brand.header] ?: error("Brand is missing"),
        model = headerMap[Header.Model.header] ?: error("Model is missing"),
        deviceUuid = headerMap[Header.DeviceUuid.header]?.toUuid() ?: error("Device uuid is missing"),
    )
}

/**
 * The client and device metadata a registry entry takes from the request headers.
 *
 * @property requestUuid The identifier of the request.
 * @property requestUtc When the client created the request.
 * @property requestSentUtc When the client sent the request.
 * @property appVersion The client app version.
 * @property os The client operating system.
 * @property osVersion The client operating system version.
 * @property brand The device brand.
 * @property model The device model.
 * @property deviceUuid The identifier of the device.
 */
private class RegistryHeaders(
    val requestUuid: Uuid,
    val requestUtc: Instant,
    val requestSentUtc: Instant,
    val appVersion: String,
    val os: OS,
    val osVersion: String,
    val brand: String,
    val model: String,
    val deviceUuid: Uuid,
)

private const val TAG = "Route"
