package com.app.builder.domain.route

import java.util.TreeMap
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Instant
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.ApplicationCall
import io.ktor.server.request.header
import io.ktor.server.request.httpMethod
import io.ktor.server.request.receive
import com.app.builder.core.config.ServerConfigs
import com.app.builder.core.coroutine.runSuspendCatching
import com.app.builder.core.locale.UNIX_EPOCH
import com.app.builder.core.locale.now
import com.app.builder.core.locale.toInstant
import com.app.builder.core.platform.Env
import com.app.builder.core.telemetry.Telemetry
import com.app.builder.data.http.Header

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
    parameters.entries().associate { [key, values] -> key to values.joinToString(separator = ",") }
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
    request.queryParameters.entries().associate { [key, values] ->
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
    request.headers.entries().associateTo(destination = TreeMap(String.CASE_INSENSITIVE_ORDER)) { [key, values] ->
        key to values.joinToString(separator = ",")
    }
}.onFailure {
    Telemetry.error(tag = TAG, message = "Unable to get header map", throwable = it)
}.getOrDefault(defaultValue = emptyMap())

/**
 * Checks whether the request body is `multipart/form-data`.
 *
 * @receiver [ApplicationCall] The context of the call.
 * @return `true` if the body has parts, `false` otherwise.
 */
fun ApplicationCall.isMultipart(): Boolean =
    request.header(name = HttpHeaders.ContentType).orEmpty().startsWith(prefix = ContentType.MultiPart.FormData.toString(), ignoreCase = true)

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

private const val TAG = "Route"
