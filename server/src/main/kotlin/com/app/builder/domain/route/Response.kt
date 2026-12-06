package com.app.builder.domain.route

import io.ktor.http.HttpStatusCode
import io.ktor.server.application.ApplicationCall
import io.ktor.server.request.httpMethod
import io.ktor.server.response.respond
import com.app.builder.core.flow.runSuspendCatching
import com.app.builder.core.telemetry.Telemetry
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
