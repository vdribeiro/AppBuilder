package com.app.builder.domain.route

import io.ktor.http.CacheControl
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.ApplicationCall
import io.ktor.server.request.httpMethod
import io.ktor.server.response.header
import io.ktor.server.response.respond
import com.app.builder.core.coroutine.runSuspendCatching
import com.app.builder.core.security.hash
import com.app.builder.core.telemetry.Telemetry
import com.app.builder.data.serializer.encode
import com.app.builder.domain.usecase.Outcome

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
 * Responds with [message] and its entity tag, to be revalidated on every use.
 * Sets [HttpHeaders.ETag] to the hash of the encoded [message] and [HttpHeaders.CacheControl] to `no-cache`,
 * then responds with [HttpStatusCode.NotModified] and no body when [HttpHeaders.IfNoneMatch] holds that tag, or with [HttpStatusCode.OK] and [message] otherwise.
 *
 * @receiver [ApplicationCall] The context of the call.
 * @param T The type of the response body.
 * @param message The response body to serialize.
 * @return `true` if [message] was sent, `false` if the caller already holds it.
 */
suspend inline fun <reified T: Any> ApplicationCall.respondRevalidated(message: T): Boolean {
    val eTag = "\"${hash(content = encode(value = message).orEmpty())}\""
    response.header(name = HttpHeaders.ETag, value = eTag)
    response.header(name = HttpHeaders.CacheControl, value = CacheControl.NoCache(visibility = null).toString())
    if (request.headers[HttpHeaders.IfNoneMatch] == eTag) {
        respondSafely(status = HttpStatusCode.NotModified, message = HttpStatusCode.NotModified)
        return false
    }
    respondSafely(status = HttpStatusCode.OK, message = message)
    return true
}

/**
 * Unwraps a successful [outcome], or responds to the call with the status code of its failure and the matching message.
 *
 * @receiver [ApplicationCall] The context of the call.
 * @param outcome The outcome of the use case.
 * @param invalid The response body for 400 Bad Request [Outcome.Invalid].
 * @param rejected The response body for 401 Unauthorized [Outcome.Rejected].
 * @param notFound The response body for 404 Not Found [Outcome.NotFound].
 * @param conflict The response body for 409 Conflict [Outcome.Conflict].
 * @param tooLarge The response body for 413 Payload Too Large [Outcome.TooLarge].
 * @param error The response body for 500 Internal Server Error [Outcome.Error].
 * @return The data of a successful [outcome], or `null` once the failure was responded to.
 */
suspend fun <T: Any> ApplicationCall.getOrRespond(
    outcome: Outcome<T>,
    invalid: String = "Invalid request",
    rejected: String = "Unauthorized",
    notFound: String = "Not found",
    conflict: String = "Conflict",
    tooLarge: String = "Payload too large",
    error: String = "Internal server error",
): T? {
    when (outcome) {
        is Outcome.Success -> return outcome.data
        Outcome.Invalid -> respondFailure(status = HttpStatusCode.BadRequest, message = invalid)
        Outcome.Rejected -> respondFailure(status = HttpStatusCode.Unauthorized, message = rejected)
        Outcome.NotFound -> respondFailure(status = HttpStatusCode.NotFound, message = notFound)
        Outcome.Conflict -> respondFailure(status = HttpStatusCode.Conflict, message = conflict)
        Outcome.TooLarge -> respondFailure(status = HttpStatusCode.PayloadTooLarge, message = tooLarge)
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
